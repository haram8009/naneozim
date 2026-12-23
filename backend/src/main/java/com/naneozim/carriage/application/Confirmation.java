package com.naneozim.carriage.application;

import com.naneozim.carriage.application.MyBagCheck.Issue;
import com.naneozim.carriage.application.MyBagCheck.Result;
import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.item.application.SharedItemAssigned;
import com.naneozim.member.application.Membership;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.function.Function;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** 확정과 취소는 같은 멤버 행에서 직렬화한다. 잠금을 얻은 뒤 현재 운반자의 짐과 규칙으로 다시 검사한다. */
@Service
public class Confirmation {

  private final Membership membership;
  private final MyBagCheck check;
  private final JdbcClient jdbc;

  Confirmation(Membership membership, MyBagCheck check, JdbcClient jdbc) {
    this.membership = membership;
    this.check = check;
    this.jdbc = jdbc;
  }

  /** 확정한 시각. 이미 확정이면 그 시각. 막는 것이 있으면 409 CONFIRMATION_BLOCKED, latest는 view로 만든 막는 것 목록. */
  @Transactional
  public OffsetDateTime confirm(
      long tripId,
      long userId,
      String warningVersion,
      Function<List<Issue>, List<? extends Record>> view) {
    long me = lockMember(tripId, userId);
    Result result = check.check(tripId, userId);
    if (result.confirmedAt() != null) {
      return result.confirmedAt();
    }
    if (!result.blockers().isEmpty()) {
      throw ApiException.conflict(ErrorCode.CONFIRMATION_BLOCKED, view.apply(result.blockers()));
    }
    if (!result.warnings().isEmpty() && !result.warningVersion().equals(warningVersion)) {
      throw ApiException.conflict(ErrorCode.CONFIRMATION_BLOCKED, view.apply(result.warnings()));
    }
    return jdbc.sql(
            "update member set confirmed_at = now(), confirmation_warning = :warning where id = :me returning confirmed_at")
        .param("warning", result.warningVersion())
        .param("me", me)
        .query(OffsetDateTime.class)
        .single();
  }

  /** 새 담당자의 멤버 행은 공용 짐보다 먼저 쓰기 잠금을 잡았다. 변경을 반영한 뒤 같은 트랜잭션에서 검사한다. */
  @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
  public void recheck(SharedItemAssigned event) {
    recheckMember(event.tripId(), event.memberId());
  }

  void recheckMember(long tripId, long memberId) {
    // 이전 규칙으로 확정 중이라도 잠금을 기다린 뒤 최신 확정 여부를 본다.
    jdbc.sql(
            "select case when confirmed_at is not null then user_id end from member where id = :id and trip_id = :trip and left_at is null for no key update")
        .param("trip", tripId)
        .param("id", memberId)
        .query(Long.class)
        .optional()
        .filter(user -> check.check(tripId, user).confirmedAt() == null)
        .ifPresent(
            user ->
                jdbc.sql("update member set confirmed_at = null where id = :id")
                    .param("id", memberId)
                    .update());
  }

  /** 확정이 아니어도 그대로 끝난다. */
  @Transactional
  public void cancel(long tripId, long userId) {
    long me = lockMember(tripId, userId);
    jdbc.sql("update member set confirmed_at = null where id = :me").param("me", me).update();
  }

  /** 잠근 뒤 나가지 않았는지 다시 본다(그 사이 나갔으면 없는 방과 같은 404). */
  private long lockMember(long tripId, long userId) {
    long me = membership.requireMemberId(tripId, userId);
    return jdbc.sql(
            "select id from member where id = :me and trip_id = :trip and left_at is null"
                + " for update")
        .param("me", me)
        .param("trip", tripId)
        .query(Long.class)
        .optional()
        .orElseThrow(() -> ApiException.of(ErrorCode.TRIP_NOT_FOUND));
  }
}
