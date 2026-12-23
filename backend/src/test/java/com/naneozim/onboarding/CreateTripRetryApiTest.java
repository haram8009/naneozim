package com.naneozim.onboarding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.Concurrent;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 여행방 만들기의 재전송 보호(S1, #749). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class CreateTripRetryApiTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(1_000_749_000L);
  private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Seoul"));

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  long userId;
  Cookie session;

  @BeforeEach
  void setUp() throws Exception {
    long kakao = KAKAO_IDS.incrementAndGet();
    session = Sessions.login(mvc, kakao);
    userId = new TripFixtures(jdbc).user(kakao);
  }

  @Test
  void 같은_키로_다시_보내면_값이_달라도_처음_만든_방을_200으로_준다() throws Exception {
    UUID key = UUID.randomUUID();
    String first = tripId(send(session, key, body("오사카")), 201);

    assertThat(tripId(send(session, key, body("오사카")), 200)).isEqualTo(first);
    // 응답을 못 받은 사이에 폼을 고쳤어도 방은 처음 그대로다
    assertThat(tripId(send(session, key, body("삿포로")), 200)).isEqualTo(first);
    assertThat(tripId(send(session, key, body("가".repeat(21))), 200)).isEqualTo(first);

    assertThat(rooms(userId)).isOne();
    assertThat(
            jdbc.queryForObject(
                "select destination from trip where public_id = ?", String.class, first))
        .isEqualTo("오사카");
  }

  @Test
  void 같은_키를_동시에_10번_보내도_방은_하나이고_모두_같은_ID를_받는다() throws Exception {
    UUID key = UUID.randomUUID();
    List<Callable<MockHttpServletResponse>> requests =
        Collections.nCopies(10, () -> send(session, key, body("오사카")));

    List<MockHttpServletResponse> responses = Concurrent.atOnce(requests);

    assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsOnly(200, 201);
    assertThat(responses).filteredOn(r -> r.getStatus() == 201).hasSize(1);
    assertThat(responses.stream().map(CreateTripRetryApiTest::tripId).distinct()).hasSize(1);
    assertThat(rooms(userId)).isOne();
  }

  @Test
  void 다른_사용자가_같은_키를_써도_각자_새_방을_만든다() throws Exception {
    UUID key = UUID.randomUUID();
    String mine = tripId(send(session, key, body("오사카")), 201);
    Cookie other = Sessions.login(mvc, KAKAO_IDS.incrementAndGet());

    assertThat(tripId(send(other, key, body("오사카")), 201)).isNotEqualTo(mine);
    assertThat(rooms(userId)).isOne();
  }

  @Test
  void 키가_없거나_다르면_보낼_때마다_새로_만든다() throws Exception {
    tripId(send(session, null, body("오사카")), 201);
    tripId(send(session, null, body("오사카")), 201);
    tripId(send(session, UUID.randomUUID(), body("오사카")), 201);
    tripId(send(session, UUID.randomUUID(), body("오사카")), 201);
    assertThat(rooms(userId)).isEqualTo(4);
  }

  @Test
  void 만들지_못한_요청의_키는_남지_않아_고쳐서_다시_보낼_수_있다() throws Exception {
    UUID key = UUID.randomUUID();
    assertThat(send(session, key, body(" ")).getStatus()).isEqualTo(400);
    assertThat(keys(userId)).isZero();
    tripId(send(session, key, body("오사카")), 201);
    assertThat(rooms(userId)).isOne();
  }

  @Test
  void UUID가_아닌_키는_400이고_방을_만들지_않는다() throws Exception {
    MockHttpServletResponse response =
        mvc.perform(
                post("/trips")
                    .cookie(session)
                    .with(csrf())
                    .header("Idempotency-Key", "not-a-uuid")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body("오사카")))
            .andReturn()
            .getResponse();
    assertThat(response.getStatus()).isEqualTo(400);
    assertThat(JsonPath.<String>read(response.getContentAsString(), "$.code"))
        .isEqualTo("INVALID_INPUT");
    assertThat(rooms(userId)).isZero();
  }

  @Test
  void 방이나_계정을_지우면_키도_함께_지운다() throws Exception {
    tripId(send(session, UUID.randomUUID(), body("오사카")), 201);
    long bare = new TripFixtures(jdbc).trip();
    jdbc.update(
        "insert into trip_create_request (user_id, idempotency_key, trip_id)"
            + " values (?, gen_random_uuid(), ?)",
        userId,
        bare);
    assertThat(keys(userId)).isEqualTo(2);

    jdbc.update("delete from trip where id = ?", bare);
    assertThat(keys(userId)).isOne();

    jdbc.update(
        "update member set user_id = null, left_at = now(), withdrawn_at = now() where user_id = ?",
        userId);
    jdbc.update("delete from app_user where id = ?", userId);
    assertThat(keys(userId)).isZero();
  }

  private MockHttpServletResponse send(Cookie as, UUID key, String json) throws Exception {
    MockHttpServletRequestBuilder request =
        post("/trips")
            .cookie(as)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json);
    if (key != null) {
      request.header("Idempotency-Key", key);
    }
    return mvc.perform(request).andReturn().getResponse();
  }

  private static String tripId(MockHttpServletResponse response, int status) {
    assertThat(response.getStatus()).isEqualTo(status);
    return tripId(response);
  }

  private static String tripId(MockHttpServletResponse response) {
    try {
      return JsonPath.read(response.getContentAsString(), "$.tripId");
    } catch (java.io.UnsupportedEncodingException e) {
      throw new IllegalStateException(e);
    }
  }

  private int rooms(long user) {
    return jdbc.queryForObject(
        "select count(*) from member where user_id = ?", Integer.class, user);
  }

  private int keys(long user) {
    return jdbc.queryForObject(
        "select count(*) from trip_create_request where user_id = ?", Integer.class, user);
  }

  private static String body(String destination) {
    return """
        {"destination":"%s","route":"INTERNATIONAL","startDate":"%s","endDate":"%s","hostName":"하람"}
        """
        .formatted(destination, TODAY.plusDays(9), TODAY.plusDays(12));
  }
}
