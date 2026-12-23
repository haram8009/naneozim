package com.naneozim.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * 카카오 계정으로 로그인한 사람(GLOSSARY 사용자). 계정에는 카카오 사용자 ID만 저장한다. 행은 {@link UserRepository#insertIfAbsent}로만
 * 만든다(persist하지 않는다).
 */
@Entity
@Table(name = "app_user")
public class User {

  @Id
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "app_user_seq")
  @SequenceGenerator(name = "app_user_seq", sequenceName = "app_user_seq", allocationSize = 50)
  private Long id;

  @Column(name = "kakao_user_id", nullable = false, unique = true)
  private long kakaoUserId;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  protected User() {}

  public Long getId() {
    return id;
  }

  public long getKakaoUserId() {
    return kakaoUserId;
  }
}
