package com.naneozim.expense.application;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** 다른 패키지가 읽는 지출 값. 홈의 여행 금액(tripAmountWon, S11)은 #22의 홈 조립기가 부른다. */
@Service
public class ExpenseQuery {

  private final JdbcClient jdbc;

  ExpenseQuery(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** 등록된 지출의 합계(여행 금액). 없으면 0. */
  public long tripAmountWon(long tripId) {
    return jdbc.sql("select coalesce(sum(amount_won), 0) from expense where trip_id = :tripId")
        .param("tripId", tripId)
        .query(Long.class)
        .single();
  }
}
