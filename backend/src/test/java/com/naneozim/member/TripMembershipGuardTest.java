package com.naneozim.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.HandlerExecutionChain;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.util.ServletRequestPathUtils;

// 여행방 경로의 멤버 확인을 서비스마다 부르는 것에 기대지 않고 한곳에서 강제한다(#304, api.md 공통 멤버 확인)
@IntegrationTest
class TripMembershipGuardTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(1_000_304_000);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  RequestMappingHandlerMapping mappings;

  long tripId;
  Cookie outsider;

  @BeforeEach
  void setUp() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    tripId = fixtures.trip();
    long host = KAKAO_IDS.incrementAndGet();
    fixtures.member(tripId, fixtures.user(host), "하람", Instant.now());
    outsider = Sessions.login(mvc, KAKAO_IDS.incrementAndGet());
  }

  /** {tripId}가 들어간 모든 API. 새 API가 생기면 저절로 들어온다. */
  private List<Endpoint> tripEndpoints() {
    List<Endpoint> found = new ArrayList<>();
    mappings
        .getHandlerMethods()
        .keySet()
        .forEach(
            info ->
                info.getPathPatternsCondition().getPatternValues().stream()
                    .filter(pattern -> pattern.contains("{tripId}"))
                    .forEach(
                        pattern ->
                            info.getMethodsCondition()
                                .getMethods()
                                .forEach(method -> found.add(new Endpoint(method, pattern)))));
    return found;
  }

  record Endpoint(RequestMethod method, String pattern) {
    String uri(long tripId) {
      return pattern
          .replace("{tripId}", TripFixtures.publicId(tripId))
          .replaceAll("\\{[^}]+}", "1");
    }
  }

  @Test
  void 멤버가_아니면_본문이_틀려도_모든_여행방_API가_없는_방과_같은_404다() throws Exception {
    List<Endpoint> endpoints = tripEndpoints();
    assertThat(endpoints).hasSizeGreaterThanOrEqualTo(23);

    for (Endpoint endpoint : endpoints) {
      // 빈 본문, 멱등키 없음: 멤버 확인이 검증보다 늦으면 400이 먼저 나온다
      mvc.perform(
              request(HttpMethod.valueOf(endpoint.method().name()), endpoint.uri(tripId))
                  .cookie(outsider)
                  .with(csrf())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("{}"))
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
    }
  }

  @Test
  void tripId를_받거나_여행방_아래에_있는_API는_모두_멤버_확인_인터셉터를_거친다() throws Exception {
    // 서비스 검사만으로도 404가 나는 GET·DELETE까지, 인터셉터가 실제로 걸리는지 처리기 체인에서 본다.
    // 경로 변수 이름이 tripId가 아니거나 /trips/{tripId} 밖에서 tripId를 받으면 실패한다
    List<Endpoint> guarded =
        mappings.getHandlerMethods().keySet().stream()
            .flatMap(
                info ->
                    info.getPathPatternsCondition().getPatternValues().stream()
                        .filter(p -> p.contains("{tripId}") || p.startsWith("/trips/{"))
                        .flatMap(
                            p ->
                                info.getMethodsCondition().getMethods().stream()
                                    .map(m -> new Endpoint(m, p))))
            .toList();
    assertThat(guarded).hasSizeGreaterThanOrEqualTo(23);

    for (Endpoint endpoint : guarded) {
      assertThat(endpoint.pattern()).as("경로 변수 이름과 자리").matches("/trips/\\{tripId}(/.*)?");
      MockHttpServletRequest request =
          new MockHttpServletRequest(endpoint.method().name(), "/api" + endpoint.uri(tripId));
      request.setContextPath("/api");
      ServletRequestPathUtils.parseAndCache(request);
      HandlerExecutionChain chain = mappings.getHandler(request);
      assertThat(chain).as(endpoint.toString()).isNotNull();
      assertThat(chain.getInterceptorList())
          .as(endpoint.toString())
          .anyMatch(i -> i.getClass().getSimpleName().equals("TripMembershipInterceptor"));
    }
  }

  @Test
  void 여행방_아래_없는_주소는_멤버가_아니어도_없는_주소_404다() throws Exception {
    mvc.perform(get("/trips/{t}/no-such-path", TripFixtures.publicId(tripId)).cookie(outsider))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }
}
