package com.naneozim.carriage.application;

import com.naneozim.carriage.application.MyBagCheck.Issue;
import com.naneozim.carriage.application.MyBagCheck.Result;
import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.member.application.Membership;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.function.Function;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 목록 확정과 취소(GLOSSARY Confirmation, S19). 확정은 막는 것만 다시 검사하고, 경고가 있어도 확정한다(NT22). 허용량 저장과 같은 멤버 행 잠금을
 * 먼저 잡아, 검사하지 않은 허용량으로 확정이 남지 않게 한다(BaggageService).
 *
 * <p>내 짐 조회와 달리 READ COMMITTED로 둔다. 내 가방을 바꾸는 쓰기는 확정을 풀며(PackingDefaults.release) 같은 멤버 행의 잠금을
 * 기다린다. 확정을 풀지 않는 변경(담당 배정, 필수 짐 이름)은 확정 뒤에 온 것과 같이 다룬다(S19, NT24). REPEATABLE READ로 쓰면 잠금을 기다리는 사이
 * 멤버 행이 커밋됐을 때 직렬화 오류가 난다(#154).
 */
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
      long tripId, long userId, Function<List<Issue>, List<? extends Record>> view) {
    long me = lockMember(tripId, userId);
    Result result = check.check(tripId, userId);
    if (result.confirmedAt() != null) {
      return result.confirmedAt();
    }
    if (!result.blockers().isEmpty()) {
      throw ApiException.conflict(ErrorCode.CONFIRMATION_BLOCKED, view.apply(result.blockers()));
    }
    return jdbc.sql("update member set confirmed_at = now() where id = :me returning confirmed_at")
        .param("me", me)
        .query(OffsetDateTime.class)
        .single();
  }

  /** 확정이 아니어도 그대로 끝난다. */
  @Transactional
  public void cancel(long tripId, long userId) {
    long me = lockMember(tripId, userId);
    jdbc.sql("update member set confirmed_at = null where id = :me").param("me", me).update();
  }

  /** 여행방 모두의 확정을 푼다(노선이 바뀜, S19). 확정하는 중인 멤버 행의 잠금을 기다렸다가 푼다. 부르는 쪽의 트랜잭션 안에서 쓴다. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void releaseAll(long tripId) {
    // 지출 등록·수정(MemberRepository.lockActiveAll)과 같은 ID 순서로 먼저 잠가 교착을 막는다
    jdbc.sql("select id from member where trip_id = :trip order by id for no key update")
        .param("trip", tripId)
        .query(Long.class)
        .list();
    jdbc.sql("update member set confirmed_at = null where trip_id = :trip")
        .param("trip", tripId)
        .update();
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
