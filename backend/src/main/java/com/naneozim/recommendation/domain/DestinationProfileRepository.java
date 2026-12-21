package com.naneozim.recommendation.domain;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface DestinationProfileRepository
    extends JpaRepository<DestinationProfile, DestinationProfile.Key> {

  /**
   * 실시간으로 만든 태그를 GENERATED로 넣는다. 같은 키가 이미 있으면(SEEDED 포함) 아무것도 하지 않는다(backend/CLAUDE.md 오류: ON
   * CONFLICT 뒤 조회). tags는 PostgreSQL 배열 글자 모양(예: {HOT,WATER})이다.
   */
  @Modifying
  @Query(
      value =
          "INSERT INTO destination_profile"
              + " (destination_key, route, start_month, tag_version, known, tags, source, created_at)"
              + " VALUES (:destinationKey, :route, :startMonth, :tagVersion, :known,"
              + " CAST(:tags AS varchar(20)[]), 'GENERATED', now())"
              + " ON CONFLICT ON CONSTRAINT destination_profile_pk DO NOTHING",
      nativeQuery = true)
  void insertGeneratedIfAbsent(
      String destinationKey,
      String route,
      int startMonth,
      int tagVersion,
      boolean known,
      String tags);

  /**
   * 같은 여행지·노선·태그 버전에서 아는 곳으로 저장된 다른 달 행 하나. 늘 붙는 태그를 12개월 같게 맞출 때 쓴다(BE #318). 사람이 검토한 SEEDED를 먼저,
   * 그다음 이른 달을 고른다.
   */
  @Query(
      value =
          "SELECT * FROM destination_profile"
              + " WHERE destination_key = :destinationKey AND route = :route"
              + " AND tag_version = :tagVersion AND start_month <> :startMonth AND known"
              + " ORDER BY (source = 'SEEDED') DESC, start_month LIMIT 1",
      nativeQuery = true)
  Optional<DestinationProfile> findKnownSibling(
      String destinationKey, String route, int tagVersion, int startMonth);

  /**
   * 같은 여행지·노선·태그 버전의 저장을 트랜잭션이 끝날 때까지 한 줄로 세운다. 다른 달 행을 찾고 저장하는 사이에 다른 달 저장이 끼면 늘 붙는 태그가 달라지기
   * 때문이다(BE #318).
   */
  @Query(
      value = "SELECT CAST(pg_advisory_xact_lock(hashtext(:lockKey)) AS text)",
      nativeQuery = true)
  String lockDestination(String lockKey);
}
