package com.naneozim.member.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * 여행방의 멤버(GLOSSARY Member). 여행방과 사용자는 ID로만 가리킨다(ADR 0007). 만들기는 여행방 만들기·참여(POST /trips, POST
 * /invites/{token}/join)에서 더한다.
 */
@Entity
@Table(name = "member")
public class Member {

  @Id
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "member_seq")
  @SequenceGenerator(name = "member_seq", sequenceName = "member_seq", allocationSize = 50)
  private Long id;

  @Column(name = "trip_id", nullable = false)
  private long tripId;

  @Column(name = "user_id", nullable = false)
  private long userId;

  @Column(nullable = false, length = 10)
  private String name;

  @Column(name = "joined_at", nullable = false)
  private Instant joinedAt;

  /** null이 아니면 나간 멤버. */
  @Column(name = "left_at")
  private Instant leftAt;

  /** null이 아니면 목록 확정. */
  @Column(name = "confirmed_at")
  private Instant confirmedAt;

  /** 이 멤버가 여행방을 마지막으로 연 때. */
  @Column(name = "last_opened_at")
  private Instant lastOpenedAt;

  protected Member() {}

  public Long getId() {
    return id;
  }

  public long getTripId() {
    return tripId;
  }

  public long getUserId() {
    return userId;
  }

  public String getName() {
    return name;
  }

  public boolean hasLeft() {
    return leftAt != null;
  }

  public Instant getLastOpenedAt() {
    return lastOpenedAt;
  }
}
