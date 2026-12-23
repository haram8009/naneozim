package com.naneozim.trip.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * 여행방(GLOSSARY Trip). 방장은 member를 ID로만 가리킨다(패키지를 넘는 참조, ADR 0007). 만들 때는 방장 없이 넣고 방장 멤버를 만든 뒤
 * {@link #assignHost}로 채운다(data-model trip).
 */
@Entity
@Table(name = "trip")
public class Trip {

  @Id
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "trip_seq")
  @SequenceGenerator(name = "trip_seq", sequenceName = "trip_seq", allocationSize = 50)
  private Long id;

  /** 주소·API의 여행방 ID(ADR 0009). 바뀌지 않는다. */
  @Column(name = "public_id", nullable = false, updatable = false, length = 16)
  private String publicId;

  @Column(name = "trip_name", length = 30)
  private String tripName;

  @Column(nullable = false, length = 20)
  private String destination;

  @Column(name = "cover_id")
  private Integer coverId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private Route route;

  @Column(name = "lodging_type", length = 20)
  private String lodgingType;

  @Column(name = "start_date", nullable = false)
  private LocalDate startDate;

  @Column(name = "end_date", nullable = false)
  private LocalDate endDate;

  /** 닫힌 여행방과 만드는 중에만 null. */
  @Column(name = "host_member_id")
  private Long hostMemberId;

  /** null이 아니면 닫힌 여행방. */
  @Column(name = "closed_at")
  private Instant closedAt;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  /** 만들 때만 정한다. 이 값이 생기기 전(V16)에 만든 방만 null(미분류)이다. */
  @Enumerated(EnumType.STRING)
  @Column(name = "beta_cohort", updatable = false, length = 8)
  private BetaCohort betaCohort;

  protected Trip() {}

  /** 숙소 유형은 12/18에 받지 않는다(log 12/02 숙소 유형 입력). 분류는 null일 수 없다(미분류는 V16 전에 만든 방뿐이다). */
  public Trip(
      String tripName,
      String destination,
      Route route,
      LocalDate startDate,
      LocalDate endDate,
      BetaCohort betaCohort,
      Integer coverId) {
    this.coverId = coverId;
    this.betaCohort = Objects.requireNonNull(betaCohort, "betaCohort");
    this.publicId = TripPublicId.next();
    this.tripName = tripName;
    this.destination = destination;
    this.route = route;
    this.startDate = startDate;
    this.endDate = endDate;
    this.createdAt = Instant.now();
  }

  public void changeCover(Integer coverId) {
    this.coverId = coverId;
  }

  public void assignHost(long memberId) {
    this.hostMemberId = memberId;
  }

  /** 여행 정보 수정(S1). 검사는 부르는 쪽이 한다. */
  public void edit(
      String tripName, String destination, Route route, LocalDate startDate, LocalDate endDate) {
    if (tripName != null) this.tripName = tripName;
    this.destination = destination;
    this.route = route;
    this.startDate = startDate;
    this.endDate = endDate;
  }

  /** 마지막 멤버가 나가면 닫는다. 닫힌 방에는 방장이 없다(S22). */
  public void close() {
    this.hostMemberId = null;
    this.closedAt = Instant.now();
  }

  public Long getId() {
    return id;
  }

  public String getPublicId() {
    return publicId;
  }

  public String getTripName() {
    return tripName;
  }

  public String getDestination() {
    return destination;
  }

  public Integer getCoverId() {
    return coverId;
  }

  public Route getRoute() {
    return route;
  }

  public LocalDate getStartDate() {
    return startDate;
  }

  public LocalDate getEndDate() {
    return endDate;
  }

  /** 출발일까지 남은 날. 출발 당일은 0, 지나면 음수다. */
  public int dDay(LocalDate today) {
    return (int) ChronoUnit.DAYS.between(today, startDate);
  }

  public Long getHostMemberId() {
    return hostMemberId;
  }

  /** V16 전에 만든 방이면 null(미분류). */
  public BetaCohort getBetaCohort() {
    return betaCohort;
  }

  public boolean isClosed() {
    return closedAt != null;
  }
}
