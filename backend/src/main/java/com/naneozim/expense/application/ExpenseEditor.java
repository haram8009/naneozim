package com.naneozim.expense.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.expense.domain.Expense;
import com.naneozim.member.application.Membership;
import jakarta.persistence.EntityManager;
import java.sql.Types;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 지출 수정·삭제(api.md 경비·정산, S12). 부른 사람·넣을 멤버 행과 지출 행을 잠근 뒤 404 → 400 → version(409) → 결제자·나눌 사람(400)
 * → 등록자·방장(403) 순서로 본다 (backend/CLAUDE.md 오류). 지출은 모든 멤버에게 보이므로 409의 latest로 새는 것은 없다.
 */
@Service
public class ExpenseEditor {

  private static final String ONLY_OWNER_OR_HOST = "등록한 사람과 방장만 고치거나 지울 수 있어요.";

  private final ExpenseService expenses;
  private final ExpenseRules rules;
  private final Membership membership;
  private final JdbcClient jdbc;
  private final EntityManager em;

  ExpenseEditor(
      ExpenseService expenses,
      ExpenseRules rules,
      Membership membership,
      JdbcClient jdbc,
      EntityManager em) {
    this.expenses = expenses;
    this.rules = rules;
    this.membership = membership;
    this.jdbc = jdbc;
    this.em = em;
  }

  /** 오래된 version이면 409와 api 계층이 넘긴 view로 만든 최신 지출(NT73). */
  @Transactional
  public ExpenseDetail update(
      long tripId,
      long userId,
      long expenseId,
      ExpenseChange in,
      Function<ExpenseDetail, Record> view) {
    long me = membership.requireMemberId(tripId, userId);
    // 새로 넣는 멤버가 그 사이 나가지 못하게 지출 행보다 먼저 잠근다(#281). 지출을 읽기 전이라 원래 있던 멤버도 함께 잠근다
    lockMembers(tripId, me, ExpenseService.requested(in.payerMemberId(), in.shareMemberIds()));
    lock(tripId, expenseId);
    Expense expense = expenses.find(tripId, expenseId);
    if (in.version() == null) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    String title = in.title() == null ? null : rules.title(in.title());
    Long amount = in.amountWon() == null ? null : rules.amount(in.amountWon());
    Long host = expenses.hostOf(tripId);
    if (expense.getVersion() != in.version()) {
      throw ApiException.conflict(
          ErrorCode.EXPENSE_VERSION_CONFLICT, view.apply(expenses.detail(expense, me, host)));
    }
    // 원래 결제자와 나눌 사람은 나갔어도 남길 수 있다(S22). 이 검사는 지금 version의 값에 기대므로 version 비교 뒤에 둔다.
    // 다른 사람이 먼저 나간 멤버를 뺐으면 400이 아니라 409와 latest다.
    Long payer =
        in.payerMemberId() == null
            ? null
            : rules.payer(tripId, in.payerMemberId(), expense.getPayerMemberId());
    Collection<Long> shares =
        in.shareMemberIds() == null
            ? null
            : rules.shares(tripId, in.shareMemberIds(), Set.copyOf(expense.getShareMemberIds()));
    requireOwnerOrHost(expense, me, host);

    jdbc.sql(
            """
            update expense
            set title = coalesce(:title, title), amount_won = coalesce(:amount, amount_won),
                payer_member_id = coalesce(:payer, payer_member_id),
                version = version + 1, updated_at = now()
            where id = :id
            """)
        .param("title", title, Types.VARCHAR)
        .param("amount", amount, Types.BIGINT)
        .param("payer", payer, Types.BIGINT)
        .param("id", expenseId)
        .update();
    if (shares != null) {
      jdbc.sql("delete from expense_share where expense_id = :id").param("id", expenseId).update();
      expenses.insertShares(expenseId, tripId, shares);
    }
    // SQL로 바꾼 행을 다시 읽는다
    em.clear();
    return expenses.detail(expenses.find(tripId, expenseId), me, host);
  }

  /** 나눌 사람 행은 FK로 함께 지워진다. 구매 지출이어도 짐의 needsPurchase는 그대로 남는다(S21). */
  @Transactional
  public void delete(long tripId, long userId, long expenseId) {
    long me = membership.requireMemberId(tripId, userId);
    lockMembers(tripId, me, List.of());
    lock(tripId, expenseId);
    Expense expense = expenses.find(tripId, expenseId);
    requireOwnerOrHost(expense, me, expenses.hostOf(tripId));
    jdbc.sql("delete from expense where id = :id").param("id", expenseId).update();
  }

  /** 부른 사람도 함께 잠근다. 잠금을 기다리는 사이 나갔으면 없는 방과 같은 404다(#473). */
  private void lockMembers(long tripId, long me, Collection<Long> memberIds) {
    if (!membership.lockWriterAndMembers(tripId, me, memberIds)) {
      throw ApiException.of(ErrorCode.TRIP_NOT_FOUND);
    }
  }

  /** 같은 지출을 동시에 고치거나 지우면 늦은 쪽은 앞 쪽이 커밋한 뒤의 version(또는 없는 지출)을 본다. */
  private void lock(long tripId, long expenseId) {
    jdbc.sql("select id from expense where id = :id and trip_id = :tripId for update")
        .param("id", expenseId)
        .param("tripId", tripId)
        .query(Long.class)
        .optional()
        .orElseThrow(() -> ApiException.of(ErrorCode.EXPENSE_NOT_FOUND));
  }

  private static void requireOwnerOrHost(Expense expense, long me, Long host) {
    if (expense.getRegisteredByMemberId() != me && !Objects.equals(host, me)) {
      throw ApiException.withMessage(ErrorCode.FORBIDDEN, ONLY_OWNER_OR_HOST);
    }
  }
}
