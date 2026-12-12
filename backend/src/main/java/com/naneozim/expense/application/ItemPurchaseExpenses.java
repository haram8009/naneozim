package com.naneozim.expense.application;

import com.naneozim.item.application.PurchaseExpenses;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** item의 구매 지출 포트(ADR 0007). 결제자 이름은 나간 멤버여도 남는다. */
@Component
class ItemPurchaseExpenses implements PurchaseExpenses {

  private final JdbcClient jdbc;

  ItemPurchaseExpenses(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<Purchase> lock(long tripId, long itemId, long viewerMemberId) {
    return jdbc.sql(
            """
            select e.id, m.name, e.amount_won,
                   coalesce(e.registered_by_member_id = :me or t.host_member_id = :me, false)
            from expense e
              join member m on m.id = e.payer_member_id
              join trip t on t.id = e.trip_id
            where e.trip_id = :tripId and e.item_id = :itemId
            for update of e
            """)
        .param("tripId", tripId)
        .param("itemId", itemId)
        .param("me", viewerMemberId)
        .query(
            (rs, row) ->
                new Purchase(rs.getLong(1), rs.getString(2), rs.getLong(3), rs.getBoolean(4)))
        .optional();
  }

  @Override
  public void delete(long expenseId) {
    jdbc.sql("delete from expense where id = :id").param("id", expenseId).update();
  }
}
