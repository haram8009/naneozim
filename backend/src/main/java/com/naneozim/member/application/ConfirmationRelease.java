package com.naneozim.member.application;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 여행방 모두의 확정 풀기(S19). 필수 짐 추가(item)와 노선 변경(onboarding)이 함께 쓰도록 둘의 아래 패키지에 둔다(ADR 0007). */
@Component
public class ConfirmationRelease {

  private final JdbcClient jdbc;

  ConfirmationRelease(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** 확정하는 중인 멤버 행의 잠금을 기다렸다가 푼다. 잠금 순서 trip → member에 맞춰 trip 행을 잠근 뒤 부른다. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void releaseAll(long tripId) {
    // 지출 등록·수정(MemberRepository.lockActiveAll)과 같은 ID 순서로 먼저 잠가 교착을 막는다(#463)
    jdbc.sql("select id from member where trip_id = :trip order by id for no key update")
        .param("trip", tripId)
        .query(Long.class)
        .list();
    jdbc.sql("update member set confirmed_at = null where trip_id = :trip")
        .param("trip", tripId)
        .update();
  }
}
