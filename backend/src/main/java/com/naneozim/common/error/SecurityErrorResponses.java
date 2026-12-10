package com.naneozim.common.error;

import com.naneozim.openapi.model.ErrorCode;
import com.naneozim.openapi.model.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Spring Security 필터에서 나는 401·403도 { code, message }로 쓴다(api.md 오류 코드). */
@Component
public class SecurityErrorResponses implements AuthenticationEntryPoint, AccessDeniedHandler {

  /** CSRF 토큰이 없거나 틀릴 때. 페이지를 새로 열면 XSRF-TOKEN 쿠키를 다시 받는다. */
  static final String CSRF_MESSAGE = "페이지를 새로 고친 뒤 다시 시도해 주세요.";

  private final JsonMapper json;
  private final AuthenticationTrustResolver trustResolver = new AuthenticationTrustResolverImpl();

  SecurityErrorResponses(JsonMapper json) {
    this.json = json;
  }

  @Override
  public void commence(
      HttpServletRequest request, HttpServletResponse response, AuthenticationException e)
      throws IOException {
    write(
        response, ErrorCode.UNAUTHENTICATED, ErrorCodes.defaultMessage(ErrorCode.UNAUTHENTICATED));
  }

  @Override
  public void handle(
      HttpServletRequest request, HttpServletResponse response, AccessDeniedException e)
      throws IOException {
    // 로그인이 없으면 CSRF보다 로그인이 먼저다. 프론트는 401만 보고 로그인 화면으로 보낸다(log 12/10).
    // 로그인한 요청의 CSRF 검사는 그대로다
    if (e instanceof CsrfException && !trustResolver.isAuthenticated(currentAuthentication())) {
      commence(request, response, new InsufficientAuthenticationException(e.getMessage(), e));
      return;
    }
    String message =
        e instanceof CsrfException ? CSRF_MESSAGE : ErrorCodes.defaultMessage(ErrorCode.FORBIDDEN);
    write(response, ErrorCode.FORBIDDEN, message);
  }

  /** CsrfFilter는 AnonymousAuthenticationFilter보다 앞이라 로그인이 없으면 null이다. */
  private static Authentication currentAuthentication() {
    return SecurityContextHolder.getContextHolderStrategy().getContext().getAuthentication();
  }

  private void write(HttpServletResponse response, ErrorCode code, String message)
      throws IOException {
    response.setStatus(ErrorCodes.status(code).value());
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    response.setCharacterEncoding("UTF-8");
    json.writeValue(response.getOutputStream(), new ErrorResponse(code, message, null));
  }
}
