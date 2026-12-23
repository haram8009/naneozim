package com.naneozim.auth.application;

import com.naneozim.auth.infra.KakaoClient;
import com.naneozim.common.security.LoginUser;
import java.net.URI;
import org.springframework.stereotype.Service;

/** 카카오 로그인. 카카오 호출은 트랜잭션 밖에서 하고, 사용자 저장만 UserService의 트랜잭션에서 한다. */
@Service
public class KakaoLoginService {

  private final KakaoClient kakao;
  private final UserService users;

  KakaoLoginService(KakaoClient kakao, UserService users) {
    this.kakao = kakao;
    this.users = users;
  }

  public URI authorizeUri(String state) {
    return kakao.authorizeUri(state);
  }

  /** 인가 코드로 로그인한다. 카카오가 실패하면 KakaoLoginException. */
  public LoginUser login(String code) {
    KakaoClient.Profile profile = kakao.fetchProfile(code);
    LoginUser user = users.findOrCreate(profile.id());
    return new LoginUser(user.userId(), profile.email());
  }
}
