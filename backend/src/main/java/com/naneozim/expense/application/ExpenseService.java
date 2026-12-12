package com.naneozim.expense.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.expense.domain.Expense;
import com.naneozim.expense.domain.ExpenseRepository;
import com.naneozim.item.domain.Item;
import com.naneozim.item.domain.ItemRepository;
import com.naneozim.member.application.Membership;
import com.naneozim.trip.domain.Trip;
import com.naneozim.trip.domain.TripRepository;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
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

  ExpenseService(
      ExpenseRepository expenses,
      ExpenseRules rules,
      Membership membership,
      TripRepository trips,
      ItemRepository items,
      JdbcClient jdbc,
      ExpenseQuery query) {
    this.expenses = expenses;
    this.rules = rules;
    this.membership = membership;
    this.trips = trips;
    this.items = items;
    this.jdbc = jdbc;
    this.query = query;
  }

  /** 등록 결과. created가 false면 같은 멱등키로 이미 만든 지출이다. */
  public record Created(ExpenseDetail detail, boolean created) {}

  /**
   * 같은 멱등키는 처음 만든 지출을 돌려준다(NT41). 키가 UNIQUE라 동시에 와도 INSERT … ON CONFLICT DO NOTHING이 먼저 넣은 쪽의 커밋을
   * 기다린 뒤 아무것도 하지 않고, 이어서 그 지출을 읽는다. 다른 방이나 다른 멤버가 쓴 키면 남의 지출을 돌려주지 않고 400이다.
   */
  @Transactional
  public Created create(long tripId, long userId, UUID key, NewExpense in) {
    long me = membership.requireMemberId(tripId, userId);
    if (in.itemId() != null) {
      // 구매 지출(itemId, itemVersion)은 #34에서 구현한다
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    String title = rules.title(in.title());
    long amount = rules.amount(in.amountWon());
    long payer = rules.payer(tripId, in.payerMemberId());
    Collection<Long> shares = rules.shares(tripId, in.shareMemberIds());

    Long id =
        jdbc.sql(
                """
                insert into expense (trip_id, title, amount_won, payer_member_id,
                                     registered_by_member_id, idempotency_key, version,
                                     created_at, updated_at)
                values (:tripId, :title, :amount, :payer, :me, :key, 0, now(), now())
                on conflict (idempotency_key) do nothing
                returning id
                """)
            .param("tripId", tripId)
            .param("title", title)
            .param("amount", amount)
            .param("payer", payer)
            .param("me", me)
            .param("key", key)
            .query(Long.class)
            .optional()
            .orElse(null);
    if (id == null) {
      Expense first =
          jdbc.sql("select id from expense where idempotency_key = :key")
              .param("key", key)
              .query(Long.class)
              .optional()
              .flatMap(found -> expenses.findByIdAndTripId(found, tripId))
              .filter(found -> found.getRegisteredByMemberId() == me)
              .orElseThrow(() -> ApiException.of(ErrorCode.INVALID_INPUT));
      return new Created(detail(first, me, hostOf(tripId)), false);
    }
    insertShares(id, tripId, shares);
    return new Created(detail(expenses.findById(id).orElseThrow(), me, hostOf(tripId)), true);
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
    return new ExpenseList(
        all.stream().map(ExpenseList.Row::of).toList(),
        query.tripAmountWon(tripId),
        Settlement.calculate(
            settlementMemberIds(tripId),
            all.stream()
                .map(
                    e ->
                        new Settlement.Spend(
                            e.getAmountWon(), e.getPayerMemberId(), e.getShareMemberIds()))
                .toList()));
  }

  /** 나가지 않은 멤버와, 나갔어도 지출에 나오는 멤버(data-model: 멤버는 지출과 정산에 남는다). 참여한 순서. */
  private List<Long> settlementMemberIds(long tripId) {
    return jdbc.sql(
            """
            select id from member where trip_id = :tripId and left_at is null
            union select payer_member_id from expense where trip_id = :tripId
            union select member_id from expense_share where trip_id = :tripId
            order by 1
            """)
        .param("tripId", tripId)
        .query(Long.class)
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
