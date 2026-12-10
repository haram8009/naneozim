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

/**
 * 여행방(GLOSSARY Trip). 방장은 member를 ID로만 가리킨다(패키지를 넘는 참조, ADR 0007). 만들기는 여행방 만들기(POST /trips)에서 더한다.
 */
@Entity
@Table(name = "trip")
public class Trip {

  @Id
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "trip_seq")
  @SequenceGenerator(name = "trip_seq", sequenceName = "trip_seq", allocationSize = 50)
  private Long id;

  @Column(nullable = false, length = 20)
  private String destination;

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

  protected Trip() {}

  public Long getId() {
    return id;
  }

  public String getDestination() {
    return destination;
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

  public Long getHostMemberId() {
    return hostMemberId;
  }

  public boolean isClosed() {
    return closedAt != null;
  }
}
