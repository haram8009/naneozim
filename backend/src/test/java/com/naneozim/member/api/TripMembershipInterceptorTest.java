package com.naneozim.member.api;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.naneozim.common.error.ApiException;
import java.lang.reflect.Method;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

// 인터셉터가 방 번호나 로그인 정보를 찾지 못하면 통과시키지 않고 없는 방과 같은 404로 막는다(#304 검토)
class TripMembershipInterceptorTest {

  // 멤버 확인까지 가면 안 되는 경우만 본다. 불리면 NPE로 드러난다
  private final TripMembershipInterceptor interceptor = new TripMembershipInterceptor(null);

  private static HandlerMethod handler() throws NoSuchMethodException {
    Method method = Object.class.getMethod("toString");
    return new HandlerMethod(new Object(), method);
  }

  @Test
  void 경로_변수_이름이_tripId가_아니면_404다() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/trips/1/notes");
    request.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, Map.of("id", "1"));

    assertThatThrownBy(
            () -> interceptor.preHandle(request, new MockHttpServletResponse(), handler()))
        .isInstanceOf(ApiException.class)
        .hasFieldOrPropertyWithValue("code", com.naneozim.common.error.ErrorCode.TRIP_NOT_FOUND);
  }

  @Test
  void 로그인_정보가_없으면_통과시키지_않고_404다() throws Exception {
    SecurityContextHolder.clearContext();
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/trips/1");
    request.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, Map.of("tripId", "1"));

    assertThatThrownBy(
            () -> interceptor.preHandle(request, new MockHttpServletResponse(), handler()))
        .isInstanceOf(ApiException.class)
        .hasFieldOrPropertyWithValue("code", com.naneozim.common.error.ErrorCode.TRIP_NOT_FOUND);
  }
}
