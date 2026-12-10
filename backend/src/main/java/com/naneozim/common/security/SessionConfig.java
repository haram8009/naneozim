package com.naneozim.common.security;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.session.web.http.CookieSerializer;
import org.springframework.session.web.http.DefaultCookieSerializer;
import org.springframework.session.web.http.SessionRepositoryFilter;

/**
 * 로그인 세션 쿠키(ADR 0003, log 12/09). Boot의 server.servlet.session.cookie.* 대신 여기서 정한다: 그 설정은 내장 서버가 없는
 * 테스트(MockMvc)에는 적용되지 않아, 테스트와 배포에서 쿠키가 달라진다.
 */
@Configuration
class SessionConfig {

  /** SESSION(openapi securitySchemes), HttpOnly·Secure·SameSite=Lax, Max-Age는 세션 유휴 시간과 같은 30일. */
  @Bean
  CookieSerializer cookieSerializer(@Value("${spring.session.timeout}") Duration timeout) {
    DefaultCookieSerializer serializer = new DefaultCookieSerializer();
    serializer.setCookieName("SESSION");
    serializer.setUseHttpOnlyCookie(true);
    serializer.setUseSecureCookie(true);
    serializer.setSameSite("Lax");
    serializer.setCookieMaxAge(Math.toIntExact(timeout.toSeconds()));
    return serializer;
  }

  /** 세션 쿠키 Max-Age를 요청마다 다시 30일로. Spring Session이 세션을 꺼낸 다음에 돈다. */
  @Bean
  FilterRegistrationBean<SessionCookieRefreshFilter> sessionCookieRefreshFilter(
      CookieSerializer cookieSerializer) {
    var registration =
        new FilterRegistrationBean<>(new SessionCookieRefreshFilter(cookieSerializer));
    registration.setOrder(SessionRepositoryFilter.DEFAULT_ORDER + 1);
    return registration;
  }
}
