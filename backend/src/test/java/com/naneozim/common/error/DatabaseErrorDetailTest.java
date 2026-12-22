package com.naneozim.common.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.naneozim.support.IntegrationTest;
import java.sql.Statement;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * DB 오류 메시지에 행의 값(Detail: Key (...)=(...))이 들지 않는다(#344). 처리하지 못한 예외는 메시지 없이 남기지만, 필터 단계처럼 처리기를 거치지
 * 않는 오류는 메시지를 그대로 남길 수 있다.
 */
@IntegrationTest
class DatabaseErrorDetailTest {

  @Autowired JdbcTemplate jdbc;

  @Test
  void 제약을_어긴_DB_오류의_메시지에는_넣은_값이_없다() {
    assertThatThrownBy(
            () ->
                jdbc.execute(
                    (ConnectionCallback<Void>)
                        connection -> {
                          try (Statement statement = connection.createStatement()) {
                            statement.execute("create temp table redaction_probe (v text unique)");
                            try {
                              statement.execute(
                                  "insert into redaction_probe values ('SECRET-VAL-77'), ('SECRET-VAL-77')");
                            } finally {
                              // 임시 테이블은 풀의 연결에 남으므로 지운다
                              statement.execute("drop table redaction_probe");
                            }
                          }
                          return null;
                        }))
        .isInstanceOf(DataAccessException.class)
        .satisfies(
            e -> {
              for (Throwable t = e; t != null; t = t.getCause()) {
                assertThat(String.valueOf(t.getMessage())).doesNotContain("SECRET-VAL-77");
              }
              assertThat(e.getMessage()).contains("redaction_probe_v_key");
            });
  }
}
