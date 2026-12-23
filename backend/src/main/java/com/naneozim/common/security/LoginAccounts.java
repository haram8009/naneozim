package com.naneozim.common.security;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * 세션의 사용자가 아직 있는 계정인지 본다(#467). 세션은 계정이 지워진 뒤에도 남을 수 있다. 매 요청이 아니라 계정에 새 기록을 붙이는 요청과 GET /me에서만
 * 부른다. {@link LoginUser}처럼 여러 패키지가 쓰므로 common에 둔다(ADR 0007).
 */
@Component
public class LoginAccounts {

  private final JdbcClient jdbc;

  LoginAccounts(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** 계정이 없으면 로그인하지 않은 것과 같은 401. */
  public void require(long userId) {
    find("select id from app_user where id = :id", userId);
  }

  /**
   * {@link #require}에 더해 커밋할 때까지 계정이 지워지지 않게 잠근다. 지우는 중이면 끝나기를 기다렸다가 401이다. 부르는 쪽의 트랜잭션 안에서 다른 행보다
   * 먼저 부른다(app_user → trip → member). 여행방을 잡은 채 INSERT의 계정 FK 잠금을 기다리면, 계정부터 잠그는 쪽과 교착한다. FOR KEY
   * SHARE는 JPA 쓰기 잠금(FOR NO KEY UPDATE)을 막지 못해 FOR SHARE로 잠근다.
   */
  public void lock(long userId) {
    find("select id from app_user where id = :id for share", userId);
  }

  /** 같은 사용자의 설정 변경을 순서대로 처리해 앞서 저장한 다른 항목도 응답에 포함한다. */
  public void lockForUpdate(long userId) {
    find("select id from app_user where id = :id for no key update", userId);
  }

  private void find(String sql, long userId) {
    jdbc.sql(sql)
        .param("id", userId)
        .query(Long.class)
        .optional()
        .orElseThrow(() -> ApiException.of(ErrorCode.UNAUTHENTICATED));
  }
}
