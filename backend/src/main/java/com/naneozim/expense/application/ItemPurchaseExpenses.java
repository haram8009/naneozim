package com.naneozim.expense.application;

import com.naneozim.item.application.PurchaseExpenses;
import com.naneozim.member.domain.MemberNames;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** item의 구매 지출 포트(ADR 0007). 결제자 이름은 나간 멤버여도 남고, 탈퇴한 멤버는 경비 목록과 같은 이름이다. */
@Component
class ItemPurchaseExpenses implements PurchaseExpenses {

  private final JdbcClient jdbc;

  ItemPurchaseExpenses(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  private static final String SELECT =
      """
      select e.item_id, e.id, %s, e.amount_won,
             coalesce(e.registered_by_member_id = :me or t.host_member_id = :me, false),
             m.left_at is not null, m.withdrawn_at is not null
      from expense e
        join member m on m.id = e.payer_member_id
        join trip t on t.id = e.trip_id
      where e.trip_id = :tripId and e.item_id is not null
      """
          .formatted(MemberNames.DISPLAY_NAME);

  @Override
  public Optional<Purchase> lock(long tripId, long itemId, long viewerMemberId) {
    return rows(SELECT + " and e.item_id = :itemId for update of e", tripId, viewerMemberId)
        .param("itemId", itemId)
        .query((rs, row) -> purchase(rs))
        .optional();
  }

  @Override
  public Map<Long, Purchase> inTrip(long tripId, long viewerMemberId) {
    return rows(SELECT, tripId, viewerMemberId)
        .query((rs, row) -> Map.entry(rs.getLong(1), purchase(rs)))
        .stream()
        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
  }

  private JdbcClient.StatementSpec rows(String sql, long tripId, long viewerMemberId) {
    return jdbc.sql(sql).param("tripId", tripId).param("me", viewerMemberId);
  }

  private static Purchase purchase(ResultSet rs) throws SQLException {
    return new Purchase(
        rs.getLong(2),
        rs.getString(3),
        rs.getBoolean(6),
        rs.getBoolean(7),
        rs.getLong(4),
        rs.getBoolean(5));
  }

  @Override
  public void delete(long expenseId) {
    jdbc.sql("delete from expense where id = :id").param("id", expenseId).update();
  }
}
