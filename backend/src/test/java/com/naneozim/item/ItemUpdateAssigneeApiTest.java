package com.naneozim.item;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 공용 짐 수정에서 담당자를 함께 저장한다 (api.md 짐 PATCH, S6, GitHub #162). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class ItemUpdateAssigneeApiTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  long trip;
  long haram;
  long minji;
  long left;
  long seoyeon;
  long kakaoHaram;
  long kakaoMinji;
  long kakaoSeoyeon;

  @BeforeEach
  void setUp() {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    kakaoHaram = 80_000 + trip * 10 + 1;
    kakaoMinji = kakaoHaram + 1;
    kakaoSeoyeon = kakaoHaram + 3;
    haram = fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    minji = fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
    seoyeon = fixtures.member(trip, fixtures.user(kakaoSeoyeon), "서연", null);
    left =
        fixtures.member(
            trip, fixtures.user(kakaoHaram + 2), "준호", null, Instant.parse("2026-12-01T00:00:00Z"));
  }

  @Test
  void 짐_정보와_담당자를_함께_저장하면_체크가_풀리고_위치는_새_담당자의_기본값이다() throws Exception {
    long id = sharedItem();
    // 하람이 맡아 기내로 옮기고 챙겼다
    jdbc.update(
        "update item set assignee_member_id = ?, location = 'CABIN', checked = true where id = ?",
        haram,
        id);

    update(
            kakaoHaram,
            id,
            "{\"version\":0,\"name\":\"멀티탭 3구\",\"quantity\":2,\"weightG\":300,"
                + "\"location\":\"CABIN\",\"assigneeMemberId\":"
                + minji
                + "}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("멀티탭 3구"))
        .andExpect(jsonPath("$.quantity").value(2))
        .andExpect(jsonPath("$.weightG").value(300))
        .andExpect(jsonPath("$.assigneeMemberId").value(minji))
        .andExpect(jsonPath("$.checked").value(false))
        .andExpect(jsonPath("$.location").value("CHECKED"))
        .andExpect(jsonPath("$.version").value(1));
  }

  @Test
  void null이면_담당을_비우고_보내지_않으면_담당자를_그대로_둔다() throws Exception {
    long id = sharedItem();
    jdbc.update("update item set assignee_member_id = ? where id = ?", haram, id);

    update(kakaoMinji, id, "{\"version\":0,\"quantity\":3}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.assigneeMemberId").value(haram));
    update(kakaoMinji, id, "{\"version\":1,\"assigneeMemberId\":null}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.assigneeMemberId").isEmpty())
        .andExpect(jsonPath("$.version").value(2));
  }

  @Test
  void 담당자가_그대로면_챙김을_두고_보낸_위치를_따른다() throws Exception {
    long id = sharedItem();
    jdbc.update("update item set assignee_member_id = ?, checked = true where id = ?", haram, id);

    update(
            kakaoMinji,
            id,
            "{\"version\":0,\"location\":\"CABIN\",\"assigneeMemberId\":" + haram + "}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.assigneeMemberId").value(haram))
        .andExpect(jsonPath("$.checked").value(true))
        .andExpect(jsonPath("$.location").value("CABIN"));
  }

  @Test
  void 오래된_version이면_409와_최신_짐이고_어느_필드도_바뀌지_않는다() throws Exception {
    long id = sharedItem();
    update(kakaoMinji, id, "{\"version\":0,\"quantity\":2}").andExpect(status().isOk());

    update(kakaoHaram, id, "{\"version\":0,\"name\":\"우산\",\"assigneeMemberId\":" + haram + "}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("ITEM_VERSION_CONFLICT"))
        .andExpect(jsonPath("$.latest.name").value("멀티탭"))
        .andExpect(jsonPath("$.latest.assigneeMemberId").isEmpty())
        .andExpect(jsonPath("$.latest.version").value(1));
    assertThat(row(id)).isEqualTo("멀티탭 2 null 1");
  }

  @Test
  void 나간_멤버나_다른_방_멤버를_고르면_400이고_어느_필드도_바뀌지_않는다() throws Exception {
    long id = sharedItem();
    TripFixtures fixtures = new TripFixtures(jdbc);
    long stranger = fixtures.member(fixtures.trip(), fixtures.user(kakaoHaram + 9), "남", null);

    for (long who : new long[] {left, stranger}) {
      update(kakaoHaram, id, "{\"version\":0,\"quantity\":5,\"assigneeMemberId\":" + who + "}")
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }
    assertThat(row(id)).isEqualTo("멀티탭 1 null 0");
  }

  @Test
  void 지금_담당자가_나간_멤버여도_같은_ID를_보내면_다른_필드를_고칠_수_있다() throws Exception {
    long id = sharedItem();
    jdbc.update("update item set assignee_member_id = ? where id = ?", left, id);

    update(kakaoHaram, id, "{\"version\":0,\"name\":\"우산\",\"assigneeMemberId\":" + left + "}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("우산"))
        .andExpect(jsonPath("$.assigneeMemberId").value(left));
  }

  @Test
  @DisplayName("NT16 남의 개인 짐에 담당자를 보내도 400이 아니라 없는 ID와 같은 404다")
  void 남의_개인_짐에_담당자를_보내면_404() throws Exception {
    long minjis =
        create(kakaoMinji, "{\"category\":\"PERSONAL\",\"name\":\"일기장\",\"visible\":true}");
    String body = "{\"version\":0,\"assigneeMemberId\":" + haram + "}";

    String hidden = update(kakaoHaram, minjis, body).andReturn().getResponse().getContentAsString();
    String missing =
        update(kakaoHaram, 987_654_321L, body).andReturn().getResponse().getContentAsString();
    assertThat(hidden).isEqualTo(missing).contains("ITEM_NOT_FOUND");
  }

  @Test
  void 개인_짐과_필수_짐에_담당자를_보내면_null이어도_400이다() throws Exception {
    long personal = create(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\"양말\"}");
    long required = create(kakaoHaram, "{\"category\":\"REQUIRED\",\"name\":\"여권\"}");

    for (String assignee : new String[] {String.valueOf(haram), "null"}) {
      for (long id : new long[] {personal, required}) {
        update(
                kakaoHaram,
                id,
                "{\"version\":0,\"quantity\":2,\"assigneeMemberId\":" + assignee + "}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
            .andExpect(jsonPath("$.message").value("공용 짐에서만 할 수 있어요."));
      }
    }
    update(kakaoHaram, personal, "{\"version\":0,\"quantity\":2}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.quantity").value(2));
    update(kakaoHaram, required, "{\"version\":0,\"quantity\":2}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.quantity").value(2));
  }

  @Test
  void 이름과_담당자를_함께_바꾸면_위치는_새_이름의_품목으로_계산한다() throws Exception {
    long id = sharedItem();

    // 부탄가스는 반입 규칙이 있는 품목이라 기본 위치가 비어 있다. 옛 이름(멀티탭)으로 계산하면 위탁이 된다
    update(kakaoHaram, id, "{\"version\":0,\"name\":\"부탄가스\",\"assigneeMemberId\":" + minji + "}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.assigneeMemberId").value(minji))
        .andExpect(jsonPath("$.location").isEmpty());
  }

  @Test
  @DisplayName("NT33·NT77 공용 짐 수정 둘과 담당자 정하기와 미정인 짐 체크를 동시에 보내면 한 건만 성공한다(100회)")
  void 공용_짐_수정과_담당자_정하기와_체크를_동시에_보내면_한_건만_성공한다() throws Exception {
    Cookie h = Sessions.login(mvc, kakaoHaram);
    Cookie m = Sessions.login(mvc, kakaoMinji);
    Cookie s = Sessions.login(mvc, kakaoSeoyeon);
    for (int round = 0; round < 100; round++) {
      long id = sharedItem();
      List<Callable<String>> calls = new ArrayList<>();
      calls.add(
          () ->
              SharedItemAssigneeApiTest.result(
                  send(
                      h,
                      patch("/trips/{t}/items/{id}", publicId(trip), id),
                      "{\"version\":0,\"name\":\"멀티탭 3구\",\"assigneeMemberId\":" + haram + "}")));
      calls.add(
          () ->
              SharedItemAssigneeApiTest.result(
                  send(
                      m,
                      post("/trips/{t}/items/{id}/assignee", publicId(trip), id),
                      "{\"version\":0,\"assigneeMemberId\":" + minji + "}")));
      calls.add(
          () ->
              SharedItemAssigneeApiTest.result(
                  send(
                      s,
                      post("/trips/{t}/items/{id}/check", publicId(trip), id),
                      "{\"version\":0,\"checked\":true}")));
      calls.add(
          () ->
              SharedItemAssigneeApiTest.result(
                  send(
                      m,
                      patch("/trips/{t}/items/{id}", publicId(trip), id),
                      "{\"version\":0,\"quantity\":4,\"assigneeMemberId\":" + seoyeon + "}")));
      List<String> responses = SharedItemAssigneeApiTest.race(calls);

      long winner =
          jdbc.queryForObject("select assignee_member_id from item where id = ?", Long.class, id);
      assertThat(responses).filteredOn(r -> r.startsWith("200 ")).hasSize(1);
      assertThat(responses)
          .filteredOn(r -> r.startsWith("409 "))
          .hasSize(3)
          .allMatch(r -> r.contains("\"latest\"") && r.contains("\"assigneeMemberId\":" + winner));
      // 진 PATCH의 이름은 남지 않는다
      String name = jdbc.queryForObject("select name from item where id = ?", String.class, id);
      assertThat(name).isEqualTo(winner == haram ? "멀티탭 3구" : "멀티탭");
    }
  }

  @Test
  void 위치를_보내지_않은_지갑은_개인_짐이면_몸에_지니고_공용_짐이면_담당을_정해도_위탁이다() throws Exception {
    long personal = create(kakaoMinji, "{\"category\":\"PERSONAL\",\"name\":\"지갑\"}");
    long shared = create(kakaoMinji, "{\"category\":\"SHARED\",\"name\":\"지갑\"}");

    assertThat(location(personal)).isEqualTo("ON_BODY");
    assertThat(location(shared)).isEqualTo("CHECKED");
    update(kakaoMinji, shared, "{\"version\":0,\"assigneeMemberId\":" + haram + "}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.location").value("CHECKED"));
  }

  @Test
  void 신분증을_필수로_추가하면_다른_멤버에게도_몸에_지님으로_생긴다() throws Exception {
    long id = create(kakaoMinji, "{\"category\":\"REQUIRED\",\"name\":\"신분증\"}");

    assertThat(
            jdbc.queryForList(
                "select location from required_item_state where item_id = ?", String.class, id))
        .hasSize(3)
        .containsOnly("ON_BODY");
  }

  private String location(long id) {
    return jdbc.queryForObject("select location from item where id = ?", String.class, id);
  }

  private ResultActions send(Cookie login, MockHttpServletRequestBuilder request, String body)
      throws Exception {
    return mvc.perform(
        request.cookie(login).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
  }

  private long sharedItem() throws Exception {
    return create(kakaoMinji, "{\"category\":\"SHARED\",\"name\":\"멀티탭\"}");
  }

  private String row(long id) {
    return jdbc.queryForObject(
        "select concat_ws(' ', name, quantity, coalesce(assignee_member_id::text, 'null'), version)"
            + " from item where id = ?",
        String.class,
        id);
  }

  private long create(long kakaoUserId, String body) throws Exception {
    String json =
        mvc.perform(
                post("/trips/{t}/items", publicId(trip))
                    .cookie(Sessions.login(mvc, kakaoUserId))
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return Long.parseLong(json.replaceAll("(?s).*\"id\":(\\d+).*", "$1"));
  }

  private ResultActions update(long kakaoUserId, long id, String body) throws Exception {
    return mvc.perform(
        patch("/trips/{t}/items/{id}", publicId(trip), id)
            .cookie(Sessions.login(mvc, kakaoUserId))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }
}
