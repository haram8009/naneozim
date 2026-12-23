package com.naneozim.member.domain;

import com.naneozim.trip.domain.Trip;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface MemberRepository extends JpaRepository<Member, Long> {

  /**
   * 사용자가 나가지 않았고 닫히지 않은 방의 공개 ID(ADR 0009). 마지막으로 연 때가 늦은 순이고, 연 적이 없는 방은 뒤에 나중에 참여한 순으로 둔다(GET
   * /me, S3).
   */
  @Query(
      """
      select t.publicId from Member m, Trip t
      where t.id = m.tripId
        and m.userId = :userId and m.leftAt is null and t.closedAt is null
      order by m.lastOpenedAt desc nulls last, m.joinedAt desc, m.id desc
      """)
  List<String> findOpenTripPublicIdsByLastOpened(long userId, Limit limit);

  /** 사용자가 나가지 않았고 닫히지 않은 방과 나가지 않은 멤버 수, 내가 방장인지. 출발일이 빠른 순이다(GET /me/trips, #425). */
  @Query(
      """
      select new com.naneozim.member.domain.MemberRepository$OpenTrip(
          t, (select count(o) from Member o where o.tripId = t.id and o.leftAt is null),
          case when t.hostMemberId = m.id then true else false end)
      from Member m, Trip t
      where t.id = m.tripId
        and m.userId = :userId and m.leftAt is null and t.closedAt is null
      order by t.startDate, t.endDate, t.id
      """)
  List<OpenTrip> findOpenTrips(long userId);

  record OpenTrip(Trip trip, long memberCount, boolean isHost) {}

  @Query(
      "select m.id from Member m where m.tripId = :tripId and m.userId = :userId and m.leftAt is null")
  Optional<Long> findActiveMemberId(long tripId, long userId);

  /** 공개 ID의 방에서 사용자가 나가지 않은 멤버이면 그 방의 내부 ID(#305). 멤버 확인과 공개 ID 바꾸기를 한 쿼리로 한다. */
  @Query(
      """
      select t.id from Member m, Trip t
      where t.id = m.tripId and t.publicId = :publicTripId
        and m.userId = :userId and m.leftAt is null
      """)
  Optional<Long> findActiveTripId(String publicTripId, long userId);

  /** 마지막으로 연 때만 고친다. 엔티티로 고치면 행 전체를 다시 써서 그 사이 커밋된 확정·나가기를 덮는다. 그 사이 나갔으면 고치지 않는다. */
  @Modifying
  @Query(
      "update Member m set m.lastOpenedAt = :openedAt where m.id = :memberId and m.leftAt is null")
  void markOpened(long memberId, Instant openedAt);

  /** 방에서 나간다(S22). left_at만 고쳐 그 사이 커밋된 확정·이름을 덮지 않는다. 다시 참여하면 이 행을 다시 쓴다. */
  @Modifying
  @Query("update Member m set m.leftAt = :leftAt where m.id = :memberId and m.leftAt is null")
  void markLeft(long memberId, Instant leftAt);

  @Modifying
  @Query(
      value =
          "update item_recommendation set action='DISMISS' where member_id=:memberId and action='SHOWN'",
      nativeQuery = true)
  void dismissPendingRecommendations(long memberId);

  /** 이름만 고친다. 엔티티로 쓰면 행 전체를 다시 써서 그 사이 커밋된 확정을 덮는다. */
  @Modifying
  @Query("update Member m set m.name = :name where m.id = :memberId")
  void rename(long memberId, String name);

  /** 나가지 않은 멤버. 참여한 순서(방장이 먼저)다. */
  List<Member> findByTripIdAndLeftAtIsNullOrderByJoinedAtAscIdAsc(long tripId);

  /** 나간 멤버도 찾는다. 다시 참여하면 이 행을 이어 쓴다(member_trip_user_uk). */
  Optional<Member> findByTripIdAndUserId(long tripId, long userId);

  /** 나가지 않은 멤버 행을 FOR SHARE로 잠근다. 나가기의 left_at UPDATE와 차례대로 실행된다(#173). */
  @Query(
      value =
          "select id from member where id = :memberId and trip_id = :tripId and left_at is null"
              + " for share",
      nativeQuery = true)
  Optional<Long> lockActive(long memberId, long tripId);

  /**
   * 나가지 않은 멤버 행들을 ID 순서로 FOR SHARE 잠근다(#281). 지출·공용 짐을 쓰는 사람(#473, #484)과 넣을 멤버가 그 사이 나가지 못하게 한다.
   */
  @Query(
      value =
          "select id from member where trip_id = :tripId and id in (:ids) and left_at is null"
              + " order by id for share",
      nativeQuery = true)
  List<Long> lockActiveAll(long tripId, Collection<Long> ids);

  // 새 담당자의 확정을 풀 수 있으므로 처음부터 쓰기 잠금을 잡는다.
  @Query(
      value =
          "select id from member where trip_id = :tripId and id in (:ids) and left_at is null"
              + " order by id for no key update",
      nativeQuery = true)
  List<Long> lockForPacking(long tripId, Collection<Long> ids);

  @Query(
      value =
          "select id from member where trip_id = :tripId and left_at is null"
              + " order by id for no key update",
      nativeQuery = true)
  List<Long> lockAllForPacking(long tripId);

  boolean existsByIdAndTripIdAndLeftAtIsNull(long id, long tripId);

  /** 나가지 않은 멤버 행을 FOR UPDATE로 잠근다. 처음 개인 짐 고르기를 두 번 보내도 차례대로 실행된다. 잠금 순서 trip → member. */
  @Query(
      value =
          "select id from member where trip_id = :tripId and user_id = :userId and left_at is null"
              + " for update",
      nativeQuery = true)
  Optional<Long> lockActiveForUpdate(long tripId, long userId);

  /** 처음 개인 짐을 고른 때를 적는다. 이미 골랐으면 고치지 않고 0을 준다. 엔티티로 쓰면 행 전체를 다시 써서 그 사이 커밋된 확정·이름을 덮는다. */
  @Modifying
  @Query(
      "update Member m set m.initialItemsChosenAt = :chosenAt"
          + " where m.id = :memberId and m.initialItemsChosenAt is null")
  int markInitialItemsChosen(long memberId, Instant chosenAt);

  @Query("select m.initialItemsChosenAt is not null from Member m where m.id = :memberId")
  boolean hasChosenInitialItems(long memberId);
}
