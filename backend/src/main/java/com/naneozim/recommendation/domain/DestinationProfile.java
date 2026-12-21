package com.naneozim.recommendation.domain;

import com.naneozim.reference.domain.PackingTag;
import com.naneozim.trip.domain.Route;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 여행지 태그 캐시(GLOSSARY DestinationProfile, AI 짐 추천 설계 7장 저장). 목적지 키·노선·출발 월·태그 버전마다 한 행이다. 노선이 키에 들어가므로
 * reference가 아니라 노선을 볼 수 있는 recommendation에 둔다(ADR 0007).
 */
@Entity
@Table(name = "destination_profile")
public class DestinationProfile {

  /** 키. destinationKey는 입력을 CatalogNames.normalize로 정규화한 문자열이다. */
  @Embeddable
  public record Key(
      @Column(name = "destination_key", length = 20) String destinationKey,
      @Enumerated(EnumType.STRING) @Column(name = "route", length = 20) Route route,
      @Column(name = "start_month") short startMonth,
      @Column(name = "tag_version") int tagVersion) {

    public Key(String destinationKey, Route route, int startMonth, int tagVersion) {
      this(destinationKey, route, (short) startMonth, tagVersion);
    }
  }

  /** SEEDED: 미리 만들고 사람이 검토, GENERATED: 실시간으로 만든 것. */
  public enum Source {
    SEEDED,
    GENERATED
  }

  @EmbeddedId private Key key;

  /** false면 장소가 아니거나 모르는 곳이라 태그가 없다. */
  @Column(nullable = false)
  private boolean known;

  @Enumerated(EnumType.STRING)
  @JdbcTypeCode(SqlTypes.ARRAY)
  @Column(nullable = false, columnDefinition = "varchar(20)[]")
  private List<PackingTag> tags;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private Source source;

  /** null이면 아직 사람이 검토하지 않았다. */
  @Column(name = "reviewed_at")
  private LocalDate reviewedAt;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  protected DestinationProfile() {}

  /** 실시간으로 AI가 고른 태그. 모르는 여행지면 known=false이고 태그가 없다. */
  public static DestinationProfile generated(
      String destinationKey,
      Route route,
      int startMonth,
      int tagVersion,
      boolean known,
      List<PackingTag> tags) {
    if (!known && !tags.isEmpty()) {
      throw new IllegalArgumentException("모르는 여행지는 태그가 없다");
    }
    DestinationProfile profile = new DestinationProfile();
    profile.key = new Key(destinationKey, route, startMonth, tagVersion);
    profile.known = known;
    profile.tags = new ArrayList<>(tags);
    profile.source = Source.GENERATED;
    profile.createdAt = Instant.now();
    return profile;
  }

  public Key getKey() {
    return key;
  }

  public boolean isKnown() {
    return known;
  }

  public List<PackingTag> getTags() {
    return List.copyOf(tags);
  }

  public Source getSource() {
    return source;
  }

  public LocalDate getReviewedAt() {
    return reviewedAt;
  }
}
