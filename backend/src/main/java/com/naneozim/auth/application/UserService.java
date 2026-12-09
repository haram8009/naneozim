package com.naneozim.auth.application;

import com.naneozim.auth.domain.UserRepository;
import com.naneozim.common.security.LoginUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

  private final UserRepository users;

  UserService(UserRepository users) {
    this.users = users;
  }

  /** 카카오 사용자 ID로 사용자를 찾고, 없으면 만든다. */
  @Transactional
  public LoginUser findOrCreate(long kakaoUserId) {
    users.insertIfAbsent(kakaoUserId);
    long userId = users.findByKakaoUserId(kakaoUserId).orElseThrow().getId();
    return new LoginUser(userId);
  }
}
