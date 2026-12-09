package com.naneozim.auth.api;

import com.naneozim.auth.application.KakaoLoginService;
import com.naneozim.auth.application.LoginUser;
import com.naneozim.auth.infra.KakaoLoginException;
import com.naneozim.openapi.AuthApi;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.RestController;

/** 카카오 로그인(api.md 여행방·초대·참여). state와 돌아갈 주소는 로그인 전 세션에 둔다. */
@RestController
public class AuthController implements AuthApi {

  private static final Logger log = LoggerFactory.getLogger(AuthController.class);
  static final String STATE = AuthController.class.getName() + ".state";
  static final String REDIRECT = AuthController.class.getName() + ".redirect";

  private final KakaoLoginService kakaoLogin;
  private final HttpServletRequest request;
  private final SecureRandom random = new SecureRandom();

  AuthController(KakaoLoginService kakaoLogin, HttpServletRequest request) {
    this.kakaoLogin = kakaoLogin;
    this.request = request;
  }

  @Override
  public ResponseEntity<Void> loginWithKakao(String redirect) {
    String state = newState();
    HttpSession session = request.getSession();
    session.setAttribute(STATE, state);
    session.setAttribute(REDIRECT, LoginRedirect.sanitize(redirect));
    return found(kakaoLogin.authorizeUri(state).toString());
  }

  @Override
  public ResponseEntity<Void> kakaoCallback(String code, String state, String error) {
    HttpSession session = request.getSession(false);
    String savedState = session == null ? null : (String) session.getAttribute(STATE);
    String redirect = session == null ? null : (String) session.getAttribute(REDIRECT);
    if (session != null) {
      session.removeAttribute(STATE);
      session.removeAttribute(REDIRECT);
    }
    // NT10: 카카오에서 취소하면 로그인 없이 원래 가려던 곳(미리보기)으로
    if (error != null) {
      return found(redirect != null ? redirect : LoginRedirect.HOME);
    }
    if (savedState == null || state == null || !sameState(savedState, state) || code == null) {
      return found(LoginRedirect.LOGIN_ERROR);
    }
    LoginUser user;
    try {
      user = kakaoLogin.login(code);
    } catch (KakaoLoginException e) {
      log.warn("카카오 로그인 실패", e);
      return found(LoginRedirect.LOGIN_ERROR);
    }
    signIn(user);
    return found(redirect != null ? redirect : LoginRedirect.HOME);
  }

  /** 세션 고정을 막으려고 세션 ID를 바꾼 뒤 로그인 정보를 세션에 담는다. */
  private void signIn(LoginUser user) {
    request.changeSessionId();
    SecurityContext context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(
        UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
    SecurityContextHolder.setContext(context);
    request
        .getSession()
        .setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
  }

  private String newState() {
    byte[] bytes = new byte[32];
    random.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  private static boolean sameState(String saved, String received) {
    return MessageDigest.isEqual(
        saved.getBytes(StandardCharsets.UTF_8), received.getBytes(StandardCharsets.UTF_8));
  }

  private static ResponseEntity<Void> found(String location) {
    return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(location)).build();
  }
}
