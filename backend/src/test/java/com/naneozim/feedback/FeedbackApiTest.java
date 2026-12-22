package com.naneozim.feedback;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.retention.application.RetentionCleanup;
import com.naneozim.support.Concurrent;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 의견 접수 (베타 W4, #341). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class FeedbackApiTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(3_100_000_000L);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired RetentionCleanup cleanup;

  TripFixtures fixtures;
  long kakaoId;
  Cookie session;

  @BeforeEach
  void setUp() throws Exception {
    fixtures = new TripFixtures(jdbc);
    kakaoId = KAKAO_IDS.incrementAndGet();
    session = Sessions.login(mvc, kakaoId);
  }

  @Test
  void 의견을_보내면_201과_ID이고_시트_전송_전_상태로_저장된다() throws Exception {
    MockHttpServletResponse response =
        send(
                session,
                UUID.randomUUID(),
                body("BUG", "  짐 추가 버튼이 안 눌려요  ", "/trips/abc/items", "0.4.1"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").isNumber())
            .andReturn()
            .getResponse();

    long id = ((Number) JsonPath.read(response.getContentAsString(), "$.id")).longValue();
    Map<String, Object> row = jdbc.queryForMap("select * from feedback where id = ?", id);
    assertThat(row)
        .containsEntry("user_id", fixtures.user(kakaoId))
        .containsEntry("category", "BUG")
        .containsEntry("text", "짐 추가 버튼이 안 눌려요")
        .containsEntry("screen", "/trips/abc/items")
        .containsEntry("version", "0.4.1")
        .containsEntry("sync_status", "PENDING");
    assertThat(row.get("created_at")).isNotNull();
  }

  @Test
  void 같은_키로_다시_보내면_입력을_다시_보지_않고_처음_의견을_200으로_준다() throws Exception {
    UUID key = UUID.randomUUID();
    long first =
        id(send(session, key, body("PRAISE", "좋아요", "/", "1")).andExpect(status().isCreated()));

    long again = id(send(session, key, body("NOPE", " ", "/", "1")).andExpect(status().isOk()));

    assertThat(again).isEqualTo(first);
    assertThat(countByKey(key)).isEqualTo(1);
    assertThat(jdbc.queryForObject("select text from feedback where id = ?", String.class, first))
        .isEqualTo("좋아요");
  }

  @Test
  void 같은_키를_동시에_보내도_한_건만_저장하고_모두_같은_ID를_받는다() throws Exception {
    UUID key = UUID.randomUUID();
    String body = body("SUGGESTION", "정산을 먼저 보여 주세요", "/trips/abc/expenses", "1");
    List<Callable<MockHttpServletResponse>> requests =
        Collections.nCopies(5, () -> send(session, key, body).andReturn().getResponse());

    List<MockHttpServletResponse> responses = Concurrent.atOnce(requests);

    assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsOnly(200, 201);
    assertThat(responses).filteredOn(r -> r.getStatus() == 201).hasSize(1);
    assertThat(responses.stream().map(FeedbackApiTest::id).distinct()).hasSize(1);
    assertThat(countByKey(key)).isEqualTo(1);
  }

  @Test
  void 다른_사람이_같은_키를_쓰면_따로_저장한다() throws Exception {
    UUID key = UUID.randomUUID();
    Cookie other = Sessions.login(mvc, KAKAO_IDS.incrementAndGet());

    long mine =
        id(send(session, key, body("BUG", "내 의견", "/", "1")).andExpect(status().isCreated()));
    long theirs =
        id(send(other, key, body("BUG", "다른 의견", "/", "1")).andExpect(status().isCreated()));

    assertThat(theirs).isNotEqualTo(mine);
    assertThat(countByKey(key)).isEqualTo(2);
  }

  @Test
  void 로그인하지_않으면_401이다() throws Exception {
    mvc.perform(
            post("/feedback")
                .with(csrf())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("BUG", "글", "/", "1")))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  @Test
  void 분류_글_화면_버전이_범위를_벗어나면_400이고_저장하지_않는다() throws Exception {
    long before = countMine();
    expect400(body("OTHER", "글", "/", "1"));
    expect400(body("", "글", "/", "1"));
    expect400(body("BUG", "   ", "/", "1"));
    expect400(body("BUG", "가".repeat(1001), "/", "1"));
    expect400(body("BUG", "글", "", "1"));
    expect400(body("BUG", "글", "/".repeat(101), "1"));
    expect400(body("BUG", "글", "/", ""));
    expect400(body("BUG", "글", "/", "1".repeat(41)));
    expect400("{\"category\":\"BUG\",\"text\":\"글\",\"screen\":\"/\"}");
    expect400("{\"category\":\"BUG\",\"screen\":\"/\",\"version\":\"1\"}");
    expect400("{");
    // PostgreSQL 문자열에 넣을 수 없는 NUL은 500이 아니라 입력 오류다
    expect400(body("BUG", "글\\u0000", "/", "1"));
    expect400(body("BUG", "글", "/\\u0000", "1"));
    expect400(body("BUG", "글", "/", "1\\u0000"));
    assertThat(countMine()).isEqualTo(before);

    // 글자 수는 문자(코드 포인트)로 센다: 이모지 1000개는 UTF-16으로 2000이지만 1000자다
    send(
            session,
            UUID.randomUUID(),
            body("PRAISE", "🧳".repeat(1000), "/".repeat(100), "1".repeat(40)))
        .andExpect(status().isCreated());
    send(session, UUID.randomUUID(), body("INCONVENIENCE", "가".repeat(1000), "/", "1"))
        .andExpect(status().isCreated());
  }

  @Test
  void 멱등키가_없거나_UUID가_아니면_400이다() throws Exception {
    mvc.perform(
            post("/feedback")
                .cookie(session)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("BUG", "글", "/", "1")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    mvc.perform(
            post("/feedback")
                .cookie(session)
                .with(csrf())
                .header("Idempotency-Key", "not-a-uuid")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("BUG", "글", "/", "1")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    assertThat(countMine()).isZero();
  }

  @Test
  void 보낸_글은_로그에_남기지_않는다(CapturedOutput output) throws Exception {
    String secret = "로그에-남으면-안-되는-글-" + UUID.randomUUID();
    send(session, UUID.randomUUID(), body("BUG", secret, "/", "1")).andExpect(status().isCreated());
    send(session, UUID.randomUUID(), body("NOPE", secret, "/", "1"))
        .andExpect(status().isBadRequest());

    assertThat(output.getAll()).doesNotContain(secret);
  }

  @Test
  void 계정을_정리하면_그_사람의_의견도_함께_지운다() {
    long userId = fixtures.user(KAKAO_IDS.incrementAndGet());
    jdbc.update(
        "update app_user set created_at = ? where id = ?",
        OffsetDateTime.now().minusDays(2),
        userId);
    jdbc.update(
        """
        insert into feedback (user_id, category, text, screen, version, idempotency_key)
        values (?, 'BUG', '글', '/', '1', gen_random_uuid())
        """,
        userId);

    cleanup.run();

    assertThat(exists("app_user", "id", userId)).isFalse();
    assertThat(exists("feedback", "user_id", userId)).isFalse();
  }

  private ResultActions send(Cookie session, UUID key, String body) throws Exception {
    return mvc.perform(
        post("/feedback")
            .cookie(session)
            .with(csrf())
            .header("Idempotency-Key", key.toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private void expect400(String body) throws Exception {
    send(session, UUID.randomUUID(), body)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.message").value("입력한 내용을 다시 확인해 주세요."));
  }

  private static String body(String category, String text, String screen, String version) {
    return "{\"category\":\""
        + category
        + "\",\"text\":\""
        + text
        + "\",\"screen\":\""
        + screen
        + "\",\"version\":\""
        + version
        + "\"}";
  }

  private static long id(ResultActions result) throws Exception {
    return id(result.andReturn().getResponse());
  }

  private static long id(MockHttpServletResponse response) {
    try {
      return ((Number) JsonPath.read(response.getContentAsString(), "$.id")).longValue();
    } catch (java.io.UnsupportedEncodingException e) {
      throw new IllegalStateException(e);
    }
  }

  private int countByKey(UUID key) {
    return jdbc.queryForObject(
        "select count(*) from feedback where idempotency_key = ?", Integer.class, key);
  }

  private long countMine() {
    return jdbc.queryForObject(
        "select count(*) from feedback where user_id = ?", Long.class, fixtures.user(kakaoId));
  }

  private boolean exists(String table, String column, long id) {
    return jdbc.queryForObject(
        "select exists (select 1 from " + table + " where " + column + " = ?)", Boolean.class, id);
  }
}
