package com.naneozim.auth.api;

import com.naneozim.auth.application.KakaoLoginService;
import com.naneozim.auth.application.LoginUser;
import com.naneozim.auth.infra.KakaoLoginException;
import com.naneozim.openapi.AuthApi;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.net.URI;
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

/** 카카오 로그인(api.md 여행방·초대·참여). state와 돌아갈 주소는 로그인 전 세션에 둔다(PendingLogins). */
@RestController
public class AuthController implements AuthApi {

  private static final Logger log = LoggerFactory.getLogger(AuthController.class);
  static final String PENDING = AuthController.class.getName() + ".pending";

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
    PendingLogins pending =
        session.getAttribute(PENDING) instanceof PendingLogins saved ? saved : new PendingLogins();
    pending.add(state, LoginRedirect.sanitize(redirect));
    // 세션 저장소가 바뀐 것을 알도록 다시 넣는다
    session.setAttribute(PENDING, pending);
    return found(kakaoLogin.authorizeUri(state).toString());
  }

  @Override
  public ResponseEntity<Void> kakaoCallback(String code, String state, String error) {
    HttpSession session = request.getSession(false);
    String redirect = null;
    if (session != null && session.getAttribute(PENDING) instanceof PendingLogins pending) {
      redirect = pending.take(state);
      session.setAttribute(PENDING, pending);
    }
    // NT10: 카카오에서 취소하면 로그인 없이 원래 가려던 곳(미리보기)으로
    if (error != null) {
      return found(redirect != null ? redirect : LoginRedirect.HOME);
    }
    // 이 브라우저에서 시작한 로그인이 아니면(state 불일치) 로그인하지 않는다
    if (redirect == null || code == null) {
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
    return found(redirect);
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

  private static ResponseEntity<Void> found(String location) {
    return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(location)).build();
  }
}
