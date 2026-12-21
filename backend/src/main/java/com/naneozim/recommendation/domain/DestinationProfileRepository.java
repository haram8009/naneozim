package com.naneozim.recommendation.domain;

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
}
