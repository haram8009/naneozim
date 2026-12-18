package com.naneozim.invite.domain;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface InviteRepository extends JpaRepository<Invite, Long> {

  /** 쓸 수 있는 토큰의 여행방. 없는 토큰, 폐기된 토큰, 닫힌 방의 토큰은 모두 비어 있다(data-model invite). */
  @Query(
      value =
          """
          select i.trip_id from invite i join trip t on t.id = i.trip_id
          where i.token = :token and i.revoked_at is null and t.closed_at is null
          """,
      nativeQuery = true)
  Optional<Long> findUsableTripId(String token);

  /** 그 방의 쓸 수 있는 토큰을 폐기한다(S4 내보내기). */
  @Modifying
  @Query(
      value = "update invite set revoked_at = now() where trip_id = :tripId and revoked_at is null",
      nativeQuery = true)
  void revokeActive(long tripId);

  /** 그 방의 쓸 수 있는 토큰. 방마다 하나다(invite_trip_active_uk). */
  @Query(
      value = "select token from invite where trip_id = :tripId and revoked_at is null",
      nativeQuery = true)
  Optional<String> findActiveToken(long tripId);
}
