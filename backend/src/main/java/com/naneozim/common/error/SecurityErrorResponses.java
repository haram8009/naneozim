package com.naneozim.common.error;

import com.naneozim.openapi.model.ErrorCode;
import com.naneozim.openapi.model.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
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
    String message =
        e instanceof CsrfException ? CSRF_MESSAGE : ErrorCodes.defaultMessage(ErrorCode.FORBIDDEN);
    write(response, ErrorCode.FORBIDDEN, message);
  }

  private void write(HttpServletResponse response, ErrorCode code, String message)
      throws IOException {
    response.setStatus(ErrorCodes.status(code).value());
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    response.setCharacterEncoding("UTF-8");
    json.writeValue(response.getOutputStream(), new ErrorResponse(code, message, null));
  }
}
