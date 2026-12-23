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

  /** 한 방의 나가지 않은 멤버는 이 수까지다(log 최대 인원). */
  public static final int MAX_PER_TRIP = 6;

  @Id
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "member_seq")
  @SequenceGenerator(name = "member_seq", sequenceName = "member_seq", allocationSize = 50)
  private Long id;

  @Column(name = "trip_id", nullable = false)
  private long tripId;

  /** 탈퇴한 멤버만 null. 탈퇴한 때(withdrawn_at)는 SQL로만 다룬다({@link MemberNames}). */
  @Column(name = "user_id")
  private Long userId;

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

  /** 처음 개인 짐을 고른 때. null이면 아직 고르지 않아 내 짐에 처음 들어올 때 고르는 화면을 다시 보인다(api.md 처음 짐 고르기). */
  @Column(name = "initial_items_chosen_at")
  private Instant initialItemsChosenAt;

  protected Member() {}

  /** 지금 참여하고 지금 방을 연 멤버. 이름은 앞뒤 공백을 지운 1~10자여야 한다(부르는 쪽이 검사). */
  public Member(long tripId, long userId, String name) {
    this.tripId = tripId;
    this.userId = userId;
    this.name = name;
    this.joinedAt = Instant.now();
    this.lastOpenedAt = joinedAt;
    // 처음 개인 짐은 참여한 뒤 고른다(api.md 처음 짐 고르기)
    this.initialItemsChosenAt = null;
  }

  /** 처음 개인 짐을 지금 고른 것으로 둔다. 기본 목록 전부로 방을 만든 방장(옛 POST /trips)이 쓴다. */
  public void markInitialItemsChosen() {
    this.initialItemsChosenAt = Instant.now();
  }

  /** 나간 멤버가 다시 참여한다. 확정은 풀리고 지금 방을 연 것으로 둔다(S22, log 다시 참여한 멤버). */
  public void rejoin(String name) {
    this.name = name;
    this.leftAt = null;
    this.confirmedAt = null;
    this.lastOpenedAt = Instant.now();
  }

  public Long getId() {
    return id;
  }

  public long getTripId() {
    return tripId;
  }

  /** 이 사용자의 멤버 행인지. 탈퇴한 멤버는 누구의 것도 아니다. */
  public boolean belongsTo(long userId) {
    return this.userId != null && this.userId == userId;
  }

  public String getName() {
    return name;
  }

  public boolean hasLeft() {
    return leftAt != null;
  }

  public boolean isConfirmed() {
    return confirmedAt != null;
  }

  public boolean hasChosenInitialItems() {
    return initialItemsChosenAt != null;
  }

  public Instant getLastOpenedAt() {
    return lastOpenedAt;
  }
}
