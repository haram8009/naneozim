package com.naneozim.invite.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * 초대 링크(GLOSSARY Invite). 여행방은 ID로만 가리킨다(ADR 0007). 만료는 없고, 폐기(revoked_at)는 재발급과 함께 더한다(보류, log
 * 12/07).
 */
@Entity
@Table(name = "invite")
public class Invite {

  @Id
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "invite_seq")
  @SequenceGenerator(name = "invite_seq", sequenceName = "invite_seq", allocationSize = 50)
  private Long id;

  @Column(name = "trip_id", nullable = false)
  private long tripId;

  @Column(nullable = false, length = 64)
  private String token;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  protected Invite() {}

  public Invite(long tripId, String token) {
    this.tripId = tripId;
    this.token = token;
    this.createdAt = Instant.now();
  }
}
