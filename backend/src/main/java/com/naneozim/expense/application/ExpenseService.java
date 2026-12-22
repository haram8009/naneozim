package com.naneozim.expense.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.expense.domain.Expense;
import com.naneozim.expense.domain.ExpenseRepository;
import com.naneozim.item.application.OwnItem;
import com.naneozim.item.application.PurchaseTargets;
import com.naneozim.item.domain.Item;
import com.naneozim.item.domain.ItemRepository;
import com.naneozim.item.domain.SharedItem;
import com.naneozim.member.application.Membership;
import com.naneozim.member.domain.MemberNames;
import com.naneozim.trip.domain.Trip;
import com.naneozim.trip.domain.TripRepository;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 지출 등록과 조회(api.md 경비·정산, S11, S12). */
@Service
public class ExpenseService {

  private final ExpenseRepository expenses;
  private final ExpenseRules rules;
  private final Membership membership;
  private final TripRepository trips;
  private final ItemRepository items;
  private final JdbcClient jdbc;
  private final ExpenseQuery query;
  private final PurchaseTargets targets;

  ExpenseService(
      ExpenseRepository expenses,
      ExpenseRules rules,
      Membership membership,
      TripRepository trips,
      ItemRepository items,
      JdbcClient jdbc,
      ExpenseQuery query,
      PurchaseTargets targets) {
    this.expenses = expenses;
    this.rules = rules;
    this.membership = membership;
    this.trips = trips;
    this.items = items;
    this.jdbc = jdbc;
    this.query = query;
    this.targets = targets;
  }

  /** 등록 결과. created가 false면 같은 멱등키로 이미 만든 지출이다. */
  public record Created(ExpenseDetail detail, boolean created) {}

  /**
   * 같은 멱등키는 처음 만든 지출을 돌려준다(NT41). 키가 UNIQUE라 동시에 와도 INSERT … ON CONFLICT DO NOTHING이 먼저 넣은 쪽의 커밋을
   * 기다린 뒤 아무것도 하지 않고, 이어서 그 지출을 읽는다. 다른 방이나 다른 멤버가 쓴 키면 남의 지출을 돌려주지 않고 400이다. 이미 커밋된 키는 멤버를 잠근 뒤 입력
   * 검사·짐 잠금보다 먼저 재생해서, 그 사이 결제자가 나갔거나 짐이 바뀌어도 200이다(NT97). 처음 만드는 키인데 잠금을 기다리는 사이 부른 사람이 나갔으면 없는 방과
   * 같은 404다(#473).
   *
   * <p>itemId가 있으면 구매 지출(S21). 짐 행을 먼저 잠가 같은 짐의 '샀어요'와 해제가 하나씩 처리된다. 잠근 뒤 같은 키(짐 잠금을 기다리던 동시 요청) →
   * 이미 있는 구매 지출(409 PURCHASE_EXPENSE_EXISTS, NT49) → 짐 version(409, latest는 view로 만든 짐, NT64) 순서로
   * 본다.
   */
  @Transactional
  public Created create(
      long tripId, long userId, UUID key, NewExpense in, Function<OwnItem, Record> view) {
    long me = membership.requireMemberId(tripId, userId);
    // INSERT의 여행방 FK 잠금을 먼저 잡아, 멤버 행을 잡은 채 여행방을 기다리지 않는다. 여행방부터 잠그는 필수 짐 추가와 교착한다(#463)
    jdbc.sql("select id from trip where id = :tripId for key share")
        .param("tripId", tripId)
        .query(Long.class)
        .single();
    // 부른 사람과 넣을 멤버가 그 사이 나가지 못하게 짐 행보다 먼저 잠근다(#281, #473)
    boolean active =
        membership.lockWriterAndMembers(
            tripId, me, requested(in.payerMemberId(), in.shareMemberIds()));
    // 이미 처리한 키면 입력을 다시 검사하지 않고 처음 지출을 돌려준다. 그 사이 결제자가 나가도 같다(#285).
    // 잠근 뒤에 찾아야 한다: 잠그기 전에 나간 멤버는 같은 키의 앞 요청이 커밋된 뒤에 나갔으므로 여기서 보인다
    Optional<Long> done = idByKey(key);
    if (done.isPresent()) {
      return replay(tripId, me, done);
    }
    if (!active) {
      throw ApiException.of(ErrorCode.TRIP_NOT_FOUND);
    }
    SharedItem item =
        in.itemId() == null ? null : targets.lock(tripId, me, in.itemId(), in.itemVersion());
    String title = rules.title(in.title());
    long amount = rules.amount(in.amountWon());
    long payer = rules.payer(tripId, in.payerMemberId());
    Collection<Long> shares = rules.shares(tripId, in.shareMemberIds());
    if (item != null) {
      // 같은 키 요청이 짐 잠금을 기다리는 사이 앞 요청이 커밋했으면 여기서 재생한다
      Optional<Long> replay = idByKey(key);
      if (replay.isPresent()) {
        return replay(tripId, me, replay);
      }
      if (expenses.existsByItemId(item.getId())) {
        throw ApiException.of(ErrorCode.PURCHASE_EXPENSE_EXISTS);
      }
      if (item.getVersion() != in.itemVersion()) {
        throw ApiException.conflict(
            ErrorCode.ITEM_VERSION_CONFLICT, view.apply(new OwnItem(item, item.getValues())));
      }
    }

    Long id =
        jdbc.sql(
                """
                insert into expense (trip_id, title, amount_won, payer_member_id,
                                     registered_by_member_id, item_id, idempotency_key, version,
                                     created_at, updated_at)
                values (:tripId, :title, :amount, :payer, :me, :itemId, :key, 0, now(), now())
                on conflict (idempotency_key) do nothing
                returning id
                """)
            .param("tripId", tripId)
            .param("title", title)
            .param("amount", amount)
            .param("payer", payer)
            .param("me", me)
            .param("itemId", in.itemId(), Types.BIGINT)
            .param("key", key)
            .query(Long.class)
            .optional()
            .orElse(null);
    if (id == null) {
      return replay(tripId, me, idByKey(key));
    }
    insertShares(id, tripId, shares);
    if (item != null) {
      targets.markBought(item);
    }
    return new Created(detail(expenses.findById(id).orElseThrow(), me, hostOf(tripId)), true);
  }

  /** 요청에 들어 있는 결제자와 나눌 사람. 빠진 값은 건너뛴다(검사는 {@link ExpenseRules}가 한다). */
  static List<Long> requested(Long payer, Collection<Long> shares) {
    List<Long> ids = new ArrayList<>();
    if (payer != null) {
      ids.add(payer);
    }
    if (shares != null) {
      ids.addAll(shares);
    }
    return ids;
  }

  private Optional<Long> idByKey(UUID key) {
    return jdbc.sql("select id from expense where idempotency_key = :key")
        .param("key", key)
        .query(Long.class)
        .optional();
  }

  /** 같은 키로 이미 만든 지출. 다른 방이나 다른 멤버의 지출이면 400. */
  private Created replay(long tripId, long me, Optional<Long> id) {
    Expense first =
        id.flatMap(found -> expenses.findByIdAndTripId(found, tripId))
            .filter(found -> found.getRegisteredByMemberId() == me)
            .orElseThrow(() -> ApiException.of(ErrorCode.INVALID_INPUT));
    return new Created(detail(first, me, hostOf(tripId)), false);
  }

  @Transactional(readOnly = true)
  public ExpenseDetail get(long tripId, long userId, long expenseId) {
    long me = membership.requireMemberId(tripId, userId);
    return detail(find(tripId, expenseId), me, hostOf(tripId));
  }

  /** 경비 목록(최근 것부터)과 여행 금액. 지출과 정산은 모든 멤버에게 보인다. 여행 금액은 홈과 같은 {@link ExpenseQuery}로 센다. */
  // 지출, 여행 금액, 정산 멤버를 한 스냅샷에서 읽어 여행 금액과 정산 합계가 어긋나지 않게 한다(홈 조립기와 같음)
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public ExpenseList list(long tripId, long userId) {
    membership.requireMemberId(tripId, userId);
    List<Expense> all = expenses.findAllInTrip(tripId);
    List<ExpenseList.MemberName> members = settlementMembers(tripId);
    return new ExpenseList(
        all.stream().map(ExpenseList.Row::of).toList(),
        query.tripAmountWon(tripId),
        Settlement.calculate(
            members.stream().map(ExpenseList.MemberName::memberId).toList(),
            all.stream()
                .map(
                    e ->
                        new Settlement.Spend(
                            e.getAmountWon(), e.getPayerMemberId(), e.getShareMemberIds()))
                .toList()),
        members);
  }

  /** 나가지 않은 멤버와, 나갔어도 지출에 나오는 멤버(data-model: 멤버는 지출과 정산에 남는다). 참여한 순서. */
  private List<ExpenseList.MemberName> settlementMembers(long tripId) {
    return jdbc.sql(
            """
            select m.id, %s, m.left_at is not null, m.withdrawn_at is not null from member m
            where m.trip_id = :tripId
              and (m.left_at is null
                or m.id in (select payer_member_id from expense where trip_id = :tripId)
                or m.id in (select member_id from expense_share where trip_id = :tripId))
            order by m.id
            """
                .formatted(MemberNames.DISPLAY_NAME))
        .param("tripId", tripId)
        .query(
            (rs, i) ->
                new ExpenseList.MemberName(
                    rs.getLong(1), rs.getString(2), rs.getBoolean(3), rs.getBoolean(4)))
        .list();
  }

  Expense find(long tripId, long expenseId) {
    return expenses
        .findByIdAndTripId(expenseId, tripId)
        .orElseThrow(() -> ApiException.of(ErrorCode.EXPENSE_NOT_FOUND));
  }

  void insertShares(long expenseId, long tripId, Collection<Long> shares) {
    for (long member : shares) {
      jdbc.sql(
              "insert into expense_share (expense_id, member_id, trip_id)"
                  + " values (:expenseId, :member, :tripId)")
          .param("expenseId", expenseId)
          .param("member", member)
          .param("tripId", tripId)
          .update();
    }
  }

  Long hostOf(long tripId) {
    return trips.findById(tripId).map(Trip::getHostMemberId).orElse(null);
  }

  ExpenseDetail detail(Expense expense, long me, Long host) {
    String itemName =
        expense.getItemId() == null
            ? null
            : items.findById(expense.getItemId()).map(Item::getName).orElse(null);
    boolean canEdit = expense.getRegisteredByMemberId() == me || Objects.equals(host, me);
    return ExpenseDetail.of(expense, itemName, canEdit);
  }
}
