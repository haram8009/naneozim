package com.naneozim.support;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import org.springframework.jdbc.core.JdbcTemplate;

/** 요청이 잠금 앞에 서는 순서를 정해 경쟁을 재현한다. 테스트가 따로 연 연결이 잠금을 쥐고, 요청이 그 앞에 섰는지 본다. */
public final class LockWaits {

  private LockWaits() {}

  /** 테스트가 쥔 연결에서 SQL을 실행한다. 커밋하거나 되돌릴 때까지 잠금이 남는다. */
  public static void run(Connection connection, String sql) throws SQLException {
    try (PreparedStatement statement = connection.prepareStatement(sql)) {
      statement.execute();
    }
  }

  /** 잠금을 기다리는 연결이 count개가 될 때까지 기다린다(최대 10초). */
  public static void await(JdbcTemplate jdbc, int count) throws InterruptedException {
    for (int i = 0; i < 200; i++) {
      Long waiting =
          jdbc.queryForObject(
              "select count(*) from pg_stat_activity"
                  + " where datname = current_database() and wait_event_type = 'Lock'",
              Long.class);
      if (waiting >= count) {
        return;
      }
      Thread.sleep(50);
    }
    throw new AssertionError("요청 " + count + "개가 잠금을 기다리지 않는다");
  }
}
