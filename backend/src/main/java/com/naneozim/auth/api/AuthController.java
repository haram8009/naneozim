package com.naneozim.auth.api;

import com.naneozim.auth.application.KakaoLoginService;
import com.naneozim.auth.infra.KakaoLoginException;
import com.naneozim.common.error.SafeThrowable;
import com.naneozim.common.security.CsrfTokenRotation;
import com.naneozim.common.security.LoginUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.net.URI;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 카카오 로그인과 로그아웃(api.md 여행방·초대·참여). state와 돌아갈 주소는 로그인 전 세션에 둔다(PENDING). */
@RestController
public class AuthController {

  private static final Logger log = LoggerFactory.getLogger(AuthController.class);

  /** 카카오로 보낸 뒤 아직 돌아오지 않은 로그인. 세션 속성 이름 끝에 state를 붙이고 값은 돌아갈 주소다. */
  static final String PENDING = AuthController.class.getName() + ".pending.";

  /** 세션 하나에 둘 수 있는 대기 로그인 수. 넘으면 모두 지우고 새로 시작한다. */
  private static final int MAX_PENDING = 5;

  private final KakaoLoginService kakaoLogin;
  private final HttpServletRequest request;
  private final CsrfTokenRotation csrfTokenRotation;
  private final SecureRandom random = new SecureRandom();

  AuthController(
      KakaoLoginService kakaoLogin,
      HttpServletRequest request,
      CsrfTokenRotation csrfTokenRotation) {
    this.kakaoLogin = kakaoLogin;
    this.request = request;
    this.csrfTokenRotation = csrfTokenRotation;
  }

  @GetMapping("/auth/kakao/login")
  ResponseEntity<Void> loginWithKakao(@RequestParam(required = false) String redirect) {
    String state = newState();
    HttpSession session = request.getSession();
    // 초대 링크를 두 탭에서 열어 로그인을 두 번 시작해도 둘 다 마칠 수 있게 state마다 속성을 따로 둔다.
    // 한 속성을 읽고 고쳐 쓰면 동시에 온 요청끼리 덮어쓴다(Spring Session JDBC는 속성 단위로 저장)
    List<String> pending =
        Collections.list(session.getAttributeNames()).stream()
            .filter(name -> name.startsWith(PENDING))
            .toList();
    if (pending.size() >= MAX_PENDING) {
      pending.forEach(session::removeAttribute);
    }
    session.setAttribute(PENDING + state, LoginRedirect.sanitize(redirect));
    return found(kakaoLogin.authorizeUri(state).toString());
  }

  @GetMapping("/auth/kakao/callback")
  ResponseEntity<Void> kakaoCallback(
      @RequestParam(required = false) String code,
      @RequestParam(required = false) String state,
      @RequestParam(required = false) String error) {
    HttpSession session = request.getSession(false);
    String redirect = null;
    if (session != null && state != null) {
      redirect = (String) session.getAttribute(PENDING + state);
      session.removeAttribute(PENDING + state);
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
      // 메시지와 원인에는 인가 코드나 카카오 응답이 실릴 수 있어 종류만 남긴다(#344)
      log.warn("카카오 로그인 실패 type={}", SafeThrowable.types(e));
      return found(LoginRedirect.LOGIN_ERROR);
    }
    signIn(user);
    return found(redirect);
  }

  /** 이 브라우저의 세션만 끝낸다(#425). 쿠키는 Spring Session이 지운다. 로그인한 동안 쓴 CSRF 토큰도 새로 바꾼다. */
  @PostMapping("/auth/logout")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void logout() {
    HttpSession session = request.getSession(false);
    if (session != null) {
      session.invalidate();
    }
    SecurityContextHolder.clearContext();
    csrfTokenRotation.rotate(request);
  }

  /** 세션 고정을 막으려고 세션 ID와 CSRF 토큰을 바꾼 뒤 로그인 정보를 세션에 담는다. */
  private void signIn(LoginUser user) {
    request.changeSessionId();
    csrfTokenRotation.rotate(request);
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
