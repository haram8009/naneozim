package com.naneozim.recommendation.domain;

import com.naneozim.reference.domain.PackingTag;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 여행방을 만들 때 쓴 추천(GLOSSARY TripRecommendation). 멤버가 참여하면 이 태그로 개인 추천을 만들고 AI를 다시 부르지 않는다. 여행방은 ID로만
 * 가리킨다(ADR 0007).
 */
@Entity
@Table(name = "trip_recommendation")
public class TripRecommendation {

  @Id
  @Column(name = "trip_id")
  private Long tripId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private RecommendationStatus status;

  @Enumerated(EnumType.STRING)
  @JdbcTypeCode(SqlTypes.ARRAY)
  @Column(nullable = false, columnDefinition = "varchar(20)[]")
  private List<PackingTag> tags;

  protected TripRecommendation() {}

  private TripRecommendation(long tripId, RecommendationStatus status, List<PackingTag> tags) {
    this.tripId = tripId;
    this.status = status;
    this.tags = new ArrayList<>(tags);
  }

  /** 태그로 추천한 방. 태그는 하나 이상이다(없으면 NONE). */
  public static TripRecommendation ready(long tripId, List<PackingTag> tags) {
    if (tags.isEmpty()) {
      throw new IllegalArgumentException("READY는 태그가 하나 이상이다");
    }
    return new TripRecommendation(tripId, RecommendationStatus.READY, tags);
  }

  /** 추천 태그 없이 진행한 방(NONE·SKIPPED·OFF). */
  public static TripRecommendation without(long tripId, RecommendationStatus status) {
    if (status == RecommendationStatus.READY) {
      throw new IllegalArgumentException("READY는 ready(tripId, tags)로 만든다");
    }
    return new TripRecommendation(tripId, status, List.of());
  }

  public long getTripId() {
    return tripId;
  }

  public RecommendationStatus getStatus() {
    return status;
  }

  public List<PackingTag> getTags() {
    return List.copyOf(tags);
  }
}
