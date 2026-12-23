package com.naneozim.withdrawal.application;

import com.naneozim.common.security.LoginUser;
import com.naneozim.onboarding.application.TripLeave;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 계정과 개인 기록을 한 트랜잭션에서 지운다(docs/plan/withdrawal.md 1장). 나간 방과 닫힌 방의 기록도 지우고, 지출과 공용 짐은 남긴다. 여러 패키지의
 * 표를 함께 지우므로 엔티티 대신 SQL을 쓴다. 지우는 표를 바꾸면 복원 뒤 재삭제(infra/reapply-withdrawals.sql)도 고친다.
 */
@Component
class AccountErasure {

  private record Room(long memberId, long tripId, boolean active) {}

  private final JdbcClient jdbc;
  private final TripLeave trips;

  AccountErasure(JdbcClient jdbc, TripLeave trips) {
    this.jdbc = jdbc;
    this.trips = trips;
  }

  /** 카카오 사용자 ID. 계정이 이미 없으면 비어 있다. */
  @Transactional(readOnly = true)
  public Optional<Long> kakaoUserId(long userId) {
    return jdbc.sql("select kakao_user_id from app_user where id = :user")
        .param("user", userId)
        .query(Long.class)
        .optional();
  }

  /**
   * 지웠으면 true. 다른 요청이 먼저 지웠으면 아무것도 하지 않고 false. 잠금 순서는 app_user → trip(id 순서) → 내 개인 짐 → member →
   * 공용 짐이다.
   */
  @Transactional
  public boolean erase(long userId) {
    if (!lockAccount(userId)) {
      return false;
    }
    lockTrips(userId);
    List<Room> rooms = rooms(userId);
    lockPersonalItems(userId);
    for (Room room : rooms) {
      if (room.active()) {
        trips.leave(room.tripId(), userId, null);
      }
    }
    if (!rooms.isEmpty()) {
      List<Long> members = rooms.stream().map(Room::memberId).toList();
      anonymize(members);
      deletePersonal(members);
    }
    // 의견과 자주 챙기는 짐, 추천 제외는 FK로 함께 지워진다
    jdbc.sql("delete from app_user where id = :user").param("user", userId).update();
    // Spring Session의 삭제는 트랜잭션을 따로 열어 SQL로 지운다. 속성은 FK로 함께 지워진다
    jdbc.sql("delete from spring_session where principal_name = :principal")
        .param("principal", new LoginUser(userId).toString())
        .update();
    return true;
  }

  /**
   * 방 만들기·참여·의견(LoginAccounts.lock, FOR SHARE)과 다른 탈퇴를 막는다. JPA 쓰기 잠금은 FK 검사를 막지 못해 FOR UPDATE로
   * 잠근다.
   */
  private boolean lockAccount(long userId) {
    return jdbc.sql("select id from app_user where id = :user for update")
        .param("user", userId)
        .query(Long.class)
        .optional()
        .isPresent();
  }

  /** 계정을 잠그기를 기다리는 사이 참여가 커밋될 수 있어 계정을 잠근 뒤에 읽는다. id 순서라 함께 탈퇴하는 두 사람이 교착하지 않는다. */
  private void lockTrips(long userId) {
    jdbc.sql(
            """
            select id from trip where id in (select trip_id from member where user_id = :user)
            order by id for update
            """)
        .param("user", userId)
        .query(Long.class)
        .list();
  }

  /**
   * 개인 짐 수정(ItemUpdater)은 짐 행을 잡은 채 확정을 풀러 멤버 행을 기다린다. 멤버부터 고치고 짐을 지우면 교착하므로 개인 짐만 멤버보다 먼저 잠근다. 새
   * 개인 짐은 여행방 잠금(FOR UPDATE)이 막아 여기서 빠지지 않는다.
   */
  private void lockPersonalItems(long userId) {
    jdbc.sql(
            """
            select id from item
            where owner_member_id in (select id from member where user_id = :user)
            order by id for update
            """)
        .param("user", userId)
        .query(Long.class)
        .list();
  }

  private List<Room> rooms(long userId) {
    return jdbc.sql(
            """
            select id, trip_id, left_at is null from member where user_id = :user order by trip_id
            """)
        .param("user", userId)
        .query((rs, i) -> new Room(rs.getLong(1), rs.getLong(2), rs.getBoolean(3)))
        .list();
  }

  /**
   * 나간 때(left_at)는 방의 보관 기간을 셀 때 쓰므로 남긴다. 탈퇴한 때는 방을 모두 잠근 뒤의 시각이다. 트랜잭션을 시작한 시각(now())이면 늦게 끝난 사람이
   * 앞 번호가 될 수 있다. user_id를 비우면 FOR UPDATE만큼 센 잠금이 걸리므로 공용 짐을 푼(TripLeave) 뒤에 부른다.
   */
  private void anonymize(List<Long> members) {
    jdbc.sql(
            """
            update member
            set user_id = null, name = '탈퇴한 멤버', withdrawn_at = clock_timestamp(),
                confirmed_at = null, confirmation_warning = null, last_opened_at = null, initial_items_chosen_at = null
            where id in (:members)
            """)
        .param("members", members)
        .update();
  }

  private void deletePersonal(List<Long> members) {
    for (String sql :
        List.of(
            "delete from item_recommendation where member_id in (:members)",
            "delete from item_create_request where member_id in (:members)",
            "delete from item where owner_member_id in (:members)",
            "delete from required_item_state where member_id in (:members)",
            "delete from member_baggage where member_id in (:members)")) {
      jdbc.sql(sql).param("members", members).update();
    }
  }
}
