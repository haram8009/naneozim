package com.naneozim.onboarding;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

// 여행 정보 수정(api.md 방과 멤버, S1, NT55). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class EditTripApiTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(2_600_000_000L);
  private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Seoul"));
  private static final LocalDate START = TODAY.plusDays(9);
  private static final LocalDate END = START.plusDays(2);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TransactionTemplate tx;

  Cookie haram;
  Cookie minji;
  long tripId;
  long minjiId;

  @BeforeEach
  void setUp() throws Exception {
    haram = login();
    String created =
        send(
                post("/trips"),
                haram,
                """
                {"destination":"제주","route":"DOMESTIC","startDate":"%s","endDate":"%s","hostName":"하람"}
                """
                    .formatted(START, END))
            .andReturn()
            .getResponse()
            .getContentAsString();
    tripId = TripFixtures.adopt(jdbc, JsonPath.read(created, "$.tripId"));
    minji = login();
    minjiId = join(minji, "민지");
  }

  private ResultActions changeCover(Cookie user, String cover) throws Exception {
    return send(put("/trips/{t}", publicId(tripId)), user, "{\"coverId\":" + cover + "}");
  }

  @Test
  void 여행_정보와_이미지를_함께_고친다() throws Exception {
    send(
            put("/trips/{t}", publicId(tripId)),
            haram,
            """
        {"destination":"부산","route":"DOMESTIC","startDate":"%s","endDate":"%s","coverId":5}
        """
                .formatted(START, END))
        .andExpect(status().isNoContent());
    mvc.perform(get("/trips/{t}", publicId(tripId)).cookie(minji))
        .andExpect(jsonPath("$.trip.destination").value("부산"))
        .andExpect(jsonPath("$.trip.coverId").value(5));
  }

  @Test
  void 방장이_이미지를_바꾸거나_기본으로_되돌려도_확정은_유지된다() throws Exception {
    confirmAll();
    changeCover(haram, "20").andExpect(status().isNoContent());
    changeCover(minji, "1").andExpect(status().isForbidden());
    edit(haram, "제주", "DOMESTIC", START, END).andExpect(status().isNoContent());
    mvc.perform(get("/trips/{t}", publicId(tripId)).cookie(minji))
        .andExpect(jsonPath("$.trip.coverId").value(20));
    changeCover(haram, "null").andExpect(status().isNoContent());
    assertThat(jdbc.queryForObject("select cover_id from trip where id = ?", Integer.class, tripId))
        .isNull();
    assertThat(confirmed()).isEqualTo(2);
  }

  @Test
  void 여행_이미지_범위와_정수_여부를_확인한다() throws Exception {
    for (String value : List.of("0", "21", "1.5")) {
      changeCover(haram, value).andExpect(status().isBadRequest());
    }
  }

  @Test
  @DisplayName("NT55 방장이 여행 정보를 고치면 홈에 보이고 짐 목록은 그대로다")
  void 여행_정보를_고친다() throws Exception {
    List<String> items = items();
    assertThat(items).isNotEmpty();

    edit(haram, " 도쿄 ", "INTERNATIONAL", START.plusDays(1), END.plusDays(5))
        .andExpect(status().isNoContent());

    mvc.perform(get("/trips/{t}", publicId(tripId)).cookie(minji))
        .andExpect(jsonPath("$.trip.destination").value("도쿄"))
        .andExpect(jsonPath("$.trip.route").value("INTERNATIONAL"))
        .andExpect(jsonPath("$.trip.startDate").value(START.plusDays(1).toString()))
        .andExpect(jsonPath("$.trip.endDate").value(END.plusDays(5).toString()))
        .andExpect(jsonPath("$.trip.dDay").value(10));
    assertThat(items()).isEqualTo(items);
  }

  @Test
  @DisplayName("국내·국제를 바꾸면 모두의 확정이 풀리고, 목적지와 날짜만 바꾸면 그대로다")
  void 노선을_바꾸면_확정이_풀린다() throws Exception {
    confirmAll();
    edit(haram, "부산", "DOMESTIC", START.plusDays(1), END.plusDays(1))
        .andExpect(status().isNoContent());
    assertThat(confirmed()).isEqualTo(2);

    edit(haram, "부산", "INTERNATIONAL", START, END).andExpect(status().isNoContent());
    assertThat(confirmed()).isZero();
  }

  @Test
  @DisplayName("목적지·국내국제·출발 월이 바뀌면 남긴 여행지 추천을 지우고, 그 밖에는 남긴다")
  void 여행지가_바뀌면_추천을_지운다() throws Exception {
    LocalDate start = TODAY.plusMonths(2).withDayOfMonth(10);
    edit(haram, "제주", "DOMESTIC", start, start.plusDays(2)).andExpect(status().isNoContent());
    recommend();
    edit(haram, "제주", "DOMESTIC", start.plusDays(1), start.plusDays(9))
        .andExpect(status().isNoContent());
    assertThat(recommendations()).isEqualTo(1);

    edit(haram, "부산", "DOMESTIC", start, start.plusDays(2)).andExpect(status().isNoContent());
    assertThat(recommendations()).isZero();
    recommend();
    edit(haram, "부산", "INTERNATIONAL", start, start.plusDays(2)).andExpect(status().isNoContent());
    assertThat(recommendations()).isZero();
    recommend();
    LocalDate next = start.plusMonths(1);
    edit(haram, "부산", "INTERNATIONAL", next, next.plusDays(2)).andExpect(status().isNoContent());
    assertThat(recommendations()).isZero();
  }

  @Test
  @DisplayName("이미 출발한 여행은 출발일을 그대로 두면 고칠 수 있고, 다른 지난 날로는 바꿀 수 없다")
  void 출발한_여행도_고친다() throws Exception {
    LocalDate started = TODAY.minusDays(1);
    jdbc.update("update trip set start_date = ? where id = ?", started, tripId);
    edit(haram, "부산", "DOMESTIC", started, END).andExpect(status().isNoContent());
    edit(haram, "부산", "DOMESTIC", started.minusDays(1), END)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.message").value("지난 날짜는 출발일로 고를 수 없어요."));
    edit(haram, "부산", "DOMESTIC", started, started.minusDays(1))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.message").value("종료일은 출발일과 같거나 뒤여야 해요."));
  }

  @Test
  @DisplayName("입력이 틀리면 400, 방장이 아니면 403, 비멤버는 404, 비로그인은 401이고 바뀌지 않는다")
  void 여행_정보_수정_오류() throws Exception {
    edit(haram, "  ", "DOMESTIC", START, END)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    edit(haram, "가".repeat(21), "DOMESTIC", START, END)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    send(put("/trips/{t}", publicId(tripId)), haram, "{\"destination\":\"부산\"}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    edit(minji, "부산", "DOMESTIC", START, END)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"))
        .andExpect(jsonPath("$.message").value("방장만 할 수 있어요."));
    edit(login(), "부산", "DOMESTIC", START, END)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
    mvc.perform(
            put("/trips/{t}", publicId(tripId))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("부산", "DOMESTIC", START, END)))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    assertThat(
            jdbc.queryForObject("select destination from trip where id = ?", String.class, tripId))
        .isEqualTo("제주");
  }

  @Test
  @DisplayName("방장을 넘기는 중에 온 옛 방장의 수정은 넘기기가 끝난 뒤 403이고 바뀌지 않는다")
  void 방장_넘기기와_겹친다() throws Exception {
    int status =
        editWhile(
            () -> {
              jdbc.queryForObject(
                  "select id from trip where id = ? for update", Long.class, tripId);
              jdbc.update("update trip set host_member_id = ? where id = ?", minjiId, tripId);
            });
    assertThat(status).isEqualTo(403);
    assertThat(
            jdbc.queryForObject("select destination from trip where id = ?", String.class, tripId))
        .isEqualTo("제주");
  }

  @Test
  @DisplayName("옛 노선으로 확정하는 중에 노선을 바꾸면 확정이 끝난 뒤 그 확정도 푼다")
  void 확정과_노선_변경이_겹친다() throws Exception {
    int status =
        editWhile(
            () -> jdbc.update("update member set confirmed_at = now() where id = ?", minjiId));
    assertThat(status).isEqualTo(204);
    assertThat(confirmed()).isZero();
  }

  /** 다른 트랜잭션이 held를 하고 커밋하기 전에 방장이 노선을 바꾼다. */
  private int editWhile(Runnable held) throws Exception {
    CountDownLatch locked = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      Future<?> other =
          pool.submit(
              () ->
                  tx.executeWithoutResult(
                      s -> {
                        held.run();
                        locked.countDown();
                        try {
                          release.await(10, TimeUnit.SECONDS);
                        } catch (InterruptedException e) {
                          Thread.currentThread().interrupt();
                        }
                      }));
      assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
      Future<Integer> editing =
          pool.submit(
              () ->
                  edit(haram, "부산", "INTERNATIONAL", START, END)
                      .andReturn()
                      .getResponse()
                      .getStatus());
      Thread.sleep(500);
      assertThat(editing.isDone()).as("앞 트랜잭션이 끝나기를 기다린다").isFalse();
      release.countDown();
      other.get(10, TimeUnit.SECONDS);
      return editing.get(10, TimeUnit.SECONDS);
    } finally {
      release.countDown();
      pool.shutdownNow();
    }
  }

  private long join(Cookie who, String name) throws Exception {
    String token =
        jdbc.queryForObject(
            "select token from invite where trip_id = ? and revoked_at is null",
            String.class,
            tripId);
    String joined =
        send(post("/invites/{token}/join", token), who, "{\"name\":\"" + name + "\"}")
            .andReturn()
            .getResponse()
            .getContentAsString();
    return ((Number) JsonPath.read(joined, "$.memberId")).longValue();
  }

  private ResultActions edit(
      Cookie who, String destination, String route, LocalDate start, LocalDate end)
      throws Exception {
    return send(put("/trips/{t}", publicId(tripId)), who, body(destination, route, start, end));
  }

  private static String body(String destination, String route, LocalDate start, LocalDate end) {
    return """
    {"destination":"%s","route":"%s","startDate":"%s","endDate":"%s"}
    """
        .formatted(destination, route, start, end);
  }

  private List<String> items() {
    return jdbc.queryForList(
        "select id || ':' || name || ':' || quantity || ':' || version from item"
            + " where trip_id = ? order by id",
        String.class,
        tripId);
  }

  private void confirmAll() {
    jdbc.update("update member set confirmed_at = now() where trip_id = ?", tripId);
  }

  private int confirmed() {
    return jdbc.queryForObject(
        "select count(*) from member where trip_id = ? and confirmed_at is not null",
        Integer.class,
        tripId);
  }

  private void recommend() {
    jdbc.update(
        "insert into trip_recommendation (trip_id, status, tags) values (?, 'OFF', '{}')", tripId);
  }

  private int recommendations() {
    return jdbc.queryForObject(
        "select count(*) from trip_recommendation where trip_id = ?", Integer.class, tripId);
  }

  private ResultActions send(MockHttpServletRequestBuilder request, Cookie who, String body)
      throws Exception {
    return mvc.perform(
        request.cookie(who).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
  }

  private Cookie login() throws Exception {
    return Sessions.login(mvc, KAKAO_IDS.incrementAndGet());
  }
}
