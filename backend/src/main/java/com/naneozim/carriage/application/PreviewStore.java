package com.naneozim.carriage.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.common.security.LoginAccounts;
import com.naneozim.member.application.Membership;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class PreviewStore {
  private final JdbcClient jdbc;
  private final LoginAccounts accounts;
  private final Membership membership;
  private final ObjectMapper json;

  PreviewStore(JdbcClient jdbc, LoginAccounts accounts, Membership membership, ObjectMapper json) {
    this.jdbc = jdbc;
    this.accounts = accounts;
    this.membership = membership;
    this.json = json;
  }

  byte[] hash(Object value) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(value));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  // 계산 전에 이전 안을 폐기한다. 동시에 시작한 계산은 마지막 요청만 발급할 수 있다.
  @Transactional
  public long begin(long trip, long user, String session, UUID request) {
    accounts.lock(user);
    long member = membership.requireMemberId(trip, user);
    checkMember(trip, member);
    // 세션을 바꿔도 같은 멤버의 최근 다섯 요청을 한 행에서 비교하고 갱신한다.
    int accepted =
        jdbc.sql(
                """
      insert into distribution_requests as r values (?, ?, array[clock_timestamp()])
      on conflict(member_id) do update set recent = array_prepend(clock_timestamp(), r.recent[1:4])
      where r.recent[5] is null or r.recent[5] <= clock_timestamp() - interval '1 minute'
      """)
            .params(member, user)
            .update();
    if (accepted == 0) throw ApiException.of(ErrorCode.RATE_LIMITED);
    jdbc.sql(
            """
      insert into distribution_preview(trip_id,member_id,user_id,session_hash,request_id,expires_at)
      values (?,?,?,?,?,now()+interval '15 minutes')
      on conflict(member_id,session_hash) do update set request_id=excluded.request_id,
        expires_at=excluded.expires_at,preview_id=null,input_hash=null,assignments=null
      """)
        .params(trip, member, user, hash(session), request)
        .update();
    return member;
  }

  @Transactional
  public OffsetDateTime issue(
      long trip,
      long member,
      UUID request,
      UUID preview,
      DistributionInputs.Snapshot input,
      DistributionSolver.Result result) {
    checkMember(trip, member);
    return jdbc.sql(
            """
      update distribution_preview set preview_id=?,input_hash=?,assignments=cast(? as jsonb),
        expires_at=clock_timestamp()+interval '15 minutes'
      where request_id=? and member_id=? returning expires_at
      """)
        .params(
            preview, hash(input), json.writeValueAsString(result.assignments()), request, member)
        .query(OffsetDateTime.class)
        .optional()
        .orElse(null);
  }

  private void checkMember(long trip, long member) {
    if (!membership.lockActiveMember(member, trip)) throw ApiException.of(ErrorCode.TRIP_NOT_FOUND);
  }
}
