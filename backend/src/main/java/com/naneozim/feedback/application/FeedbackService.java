package com.naneozim.feedback.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.common.security.LoginAccounts;
import com.naneozim.feedback.domain.FeedbackCategory;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 의견 접수(베타 W4, #341). 글은 로그에 남기지 않는다: 예외 메시지에도 넣지 않는다. */
@Service
public class FeedbackService {

  private static final int TEXT_MAX = 1000;
  private static final int SCREEN_MAX = 100;
  private static final int VERSION_MAX = 40;

  private final JdbcClient jdbc;
  private final LoginAccounts accounts;

  FeedbackService(JdbcClient jdbc, LoginAccounts accounts) {
    this.jdbc = jdbc;
    this.accounts = accounts;
  }

  /** 접수 결과. created가 false면 같은 사용자가 같은 멱등키로 이미 보낸 의견이다. */
  public record Received(long id, boolean created) {}

  /**
   * 같은 사용자의 같은 키는 입력을 다시 보지 않고 처음 의견을 돌려준다(지출과 같은 방식). (user_id, 키)가 UNIQUE라 동시에 와도 INSERT … ON
   * CONFLICT DO NOTHING이 먼저 넣은 쪽의 커밋을 기다린 뒤 아무것도 하지 않고, 이어서 그 의견을 읽는다. 시트 전송 상태는 PENDING으로 저장하고 보내는
   * 것은 #350이다.
   */
  @Transactional
  public Received receive(long userId, UUID key, NewFeedback in) {
    accounts.lock(userId);
    Optional<Long> done = idByKey(userId, key);
    if (done.isPresent()) {
      return new Received(done.get(), false);
    }
    FeedbackCategory category = category(in.category());
    String text = bounded(in.text() == null ? null : in.text().strip(), TEXT_MAX);
    String screen = bounded(in.screen(), SCREEN_MAX);
    String version = bounded(in.version(), VERSION_MAX);

    Optional<Long> id =
        jdbc.sql(
                """
                insert into feedback (user_id, category, text, screen, version, idempotency_key)
                values (:userId, :category, :text, :screen, :version, :key)
                on conflict (user_id, idempotency_key) do nothing
                returning id
                """)
            .param("userId", userId)
            .param("category", category.name())
            .param("text", text)
            .param("screen", screen)
            .param("version", version)
            .param("key", key)
            .query(Long.class)
            .optional();
    if (id.isPresent()) {
      return new Received(id.get(), true);
    }
    return new Received(idByKey(userId, key).orElseThrow(), false);
  }

  private Optional<Long> idByKey(long userId, UUID key) {
    // 삭제 스크립트는 계정 행을 배타 잠금하므로 조회와 접수 사이에 키가 이동하지 않는다.
    return jdbc.sql(
            """
        select id from feedback where user_id = :userId and idempotency_key = :key
        union all
        select feedback_id from erased_feedback_key
        where user_id = :userId and key_hash = sha256(int8send(user_id) || uuid_send(:key))
        """)
        .param("userId", userId)
        .param("key", key)
        .query(Long.class)
        .optional();
  }

  private static FeedbackCategory category(String value) {
    if (value != null) {
      for (FeedbackCategory category : FeedbackCategory.values()) {
        if (category.name().equals(value)) {
          return category;
        }
      }
    }
    throw ApiException.of(ErrorCode.INVALID_INPUT);
  }

  /**
   * DB VARCHAR와 명세 maxLength처럼 문자(코드 포인트)로 센다. 빈 값과 PostgreSQL 문자열에 넣을 수 없는 NUL은 받지 않는다(넣으면 500).
   */
  private static String bounded(String value, int max) {
    if (value == null
        || value.isEmpty()
        || value.indexOf('\u0000') >= 0
        || value.codePointCount(0, value.length()) > max) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    return value;
  }
}
