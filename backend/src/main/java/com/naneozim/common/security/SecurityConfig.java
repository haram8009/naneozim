package com.naneozim.common.security;

import static org.springframework.http.HttpMethod.GET;

import com.naneozim.common.error.SecurityErrorResponses;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.ResponseCookie;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.AndRequestMatcher;

/**
 * 로그인 확인과 CSRF(ADR 0003, log 12/09). 세션 쿠키로 로그인하고, 바꾸는 요청은 XSRF-TOKEN 쿠키 값을 X-XSRF-TOKEN 헤더로 받는다.
 * openapi의 security: []인 operation과 헬스 체크(/actuator/health)만 로그인 없이 연다. 지표(/actuator/metrics)는 서버
 * 안의 내부 포트({@link InternalPort})로 온 요청에만 연다.
 */
@Configuration
class SecurityConfig {

  @Bean
  SecurityFilterChain securityFilterChain(
      HttpSecurity http, SecurityErrorResponses errors, CsrfTokenRepository csrfTokens)
      throws Exception {
    http.authorizeHttpRequests(
            auth ->
                auth.requestMatchers(GET, "/auth/kakao/login", "/auth/kakao/callback")
                    .permitAll()
                    .requestMatchers(GET, "/invites/*")
                    .permitAll()
                    // 배포 뒤 확인용. 명세에 없는 운영 주소
                    .requestMatchers(GET, "/actuator/health")
                    .permitAll()
                    // 서버 안에서 보는 지표. 공개 포트(8080, Nginx가 넘기는 곳)로 오면 아래 denyAll에 걸린다
                    .requestMatchers(
                        new AndRequestMatcher(
                            request -> request.getLocalPort() == InternalPort.PORT,
                            PathPatternRequestMatcher.withDefaults()
                                .matcher(GET, "/actuator/metrics/**")))
                    .permitAll()
                    // 그 밖의 actuator(구성 요소별 health 포함)는 로그인해도 막는다
                    .requestMatchers("/actuator/**")
                    .denyAll()
                    .requestMatchers("/error")
                    .permitAll()
                    .anyRequest()
                    .authenticated())
        .csrf(csrf -> csrf.spa().csrfTokenRepository(csrfTokens))
        .exceptionHandling(e -> e.authenticationEntryPoint(errors).accessDeniedHandler(errors))
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
        .httpBasic(b -> b.disable())
        .formLogin(f -> f.disable())
        .logout(l -> l.disable())
        .requestCache(r -> r.disable());
    return http.build();
  }

  /** XSRF-TOKEN 쿠키. 프론트(/ 아래 페이지)의 JS가 읽어야 하므로 경로를 /api가 아니라 /로 둔다. */
  @Bean
  CsrfTokenRepository csrfTokenRepository() {
    CookieCsrfTokenRepository csrfTokens = CookieCsrfTokenRepository.withHttpOnlyFalse();
    csrfTokens.setCookieCustomizer(
        (ResponseCookie.ResponseCookieBuilder c) -> c.path("/").secure(true).sameSite("Lax"));
    return csrfTokens;
  }
}
