package com.naneozim.auth.domain;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, Long> {

  /** 계정 ID를 찾고 커밋할 때까지 지워지지 않게 FOR SHARE로 잠근다. 탈퇴(FOR UPDATE)가 먼저면 끝나기를 기다렸다가 비어 있다. */
  @Query(
      value = "select id from app_user where kakao_user_id = :kakaoUserId for share",
      nativeQuery = true)
  Optional<Long> lockByKakaoUserId(long kakaoUserId);

  /** 처음 로그인하면 만든다. 같은 계정이 동시에 들어와도 한 행만 남는다(backend/CLAUDE.md 오류: ON CONFLICT 뒤 조회). */
  @Modifying
  @Query(
      value =
          "INSERT INTO app_user (id, kakao_user_id, created_at)"
              + " VALUES (nextval('app_user_seq'), :kakaoUserId, now())"
              + " ON CONFLICT (kakao_user_id) DO NOTHING",
      nativeQuery = true)
  void insertIfAbsent(long kakaoUserId);
}
