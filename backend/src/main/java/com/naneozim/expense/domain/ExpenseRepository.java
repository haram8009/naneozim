package com.naneozim.expense.domain;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ExpenseRepository extends JpaRepository<Expense, Long> {

  /** 경로의 방에 있는 지출. 다른 방의 지출은 없는 지출과 같다. */
  Optional<Expense> findByIdAndTripId(long id, long tripId);

  /** 그 짐의 구매 지출이 있는지(S21). */
  boolean existsByItemId(long itemId);

  /** 최근 것부터(경비 목록, S11). */
  @Query(
      "select distinct e from Expense e left join fetch e.shareMemberIds where e.tripId = :tripId"
          + " order by e.createdAt desc, e.id desc")
  List<Expense> findAllInTrip(long tripId);
}
