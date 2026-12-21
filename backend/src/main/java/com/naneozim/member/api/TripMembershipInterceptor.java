package com.naneozim.member.api;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.common.security.LoginUser;
import com.naneozim.member.application.Membership;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

/**
 * 여행방 경로({@code /trips/{tripId}/**})에서 부른 사람이 그 방의 나가지 않은 멤버인지 컨트롤러보다 먼저 본다(#304). 아니면 없는 방과 같은 404
 * TRIP_NOT_FOUND다. 경로의 {@code tripId}는 공개 ID라(ADR 0009) 여기서 방을 찾고, 경로 변수를 내부 ID로 바꿔 컨트롤러에
 * 넘긴다(#305). 서비스도 {@link Membership#requireMemberId}를 부르지만(내 멤버 ID, 잠근 뒤 다시 확인), 새 API가 그것을 빠뜨려도
 * 여기서 막는다. 본문 검증보다 먼저라 멤버가 아니면 본문이 틀려도 404다.
 */
class TripMembershipInterceptor implements HandlerInterceptor {

  private static final String TRIP_ID = "tripId";

  private final Membership membership;

  TripMembershipInterceptor(Membership membership) {
    this.membership = membership;
  }

  @Override
  public boolean preHandle(
      HttpServletRequest request, HttpServletResponse response, Object handler) {
    // 없는 주소(정적 자원 처리기)는 지금처럼 NOT_FOUND로 둔다
    if (!(handler instanceof HandlerMethod)) {
      return true;
    }
    String raw = tripIdVariable(request);
    // 방 번호나 로그인 정보를 못 찾으면 통과시키지 않는다. 로그인이 없으면 보통은 보안 필터가 먼저 401을 준다
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (raw == null || auth == null || !(auth.getPrincipal() instanceof LoginUser user)) {
      throw ApiException.of(ErrorCode.TRIP_NOT_FOUND);
    }
    long tripId = membership.requireMemberTripId(raw, user.userId());
    // 컨트롤러와 서비스는 내부 ID만 다룬다. @PathVariable long tripId가 바꾼 값을 읽는다
    Map<String, String> variables = new LinkedHashMap<>(uriVariables(request));
    variables.put(TRIP_ID, Long.toString(tripId));
    request.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, variables);
    return true;
  }

  @SuppressWarnings("unchecked")
  private static Map<String, String> uriVariables(HttpServletRequest request) {
    return (Map<String, String>)
        request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
  }

  private static String tripIdVariable(HttpServletRequest request) {
    if (request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE)
            instanceof Map<?, ?> variables
        && variables.get(TRIP_ID) instanceof String raw) {
      return raw;
    }
    return null;
  }
}
