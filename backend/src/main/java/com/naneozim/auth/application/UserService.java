package com.naneozim.auth.application;

import com.naneozim.auth.domain.UserRepository;
import com.naneozim.common.security.LoginUser;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

  private final UserRepository users;

  UserService(UserRepository users) {
    this.users = users;
  }

  /**
   * 카카오 사용자 ID로 사용자를 찾고, 없으면 만든다. 그 계정이 탈퇴하는 중이면 끝나기를 기다렸다가 새 계정을 만든다(#470). INSERT는 아직 지우지 않고 잠그기만
   * 한 행을 기다리지 않으므로, 찾을 때 잠그고 없으면 한 번 더 만든다.
   */
  @Transactional
  public LoginUser findOrCreate(long kakaoUserId) {
    users.insertIfAbsent(kakaoUserId);
    Optional<Long> found = users.lockByKakaoUserId(kakaoUserId);
    if (found.isEmpty()) {
      users.insertIfAbsent(kakaoUserId);
      found = users.lockByKakaoUserId(kakaoUserId);
    }
    return new LoginUser(found.orElseThrow());
  }
}
