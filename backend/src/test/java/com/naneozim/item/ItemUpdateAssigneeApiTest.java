package com.naneozim.item;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 공용 짐 수정에서 담당자를 함께 저장한다 (api.md 짐 PATCH, S6, GitHub #162). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class ItemUpdateAssigneeApiTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  long trip;
  long haram;
  long minji;
  long left;
  long kakaoHaram;
  long kakaoMinji;

  @BeforeEach
  void setUp() {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    kakaoHaram = 80_000 + trip * 10 + 1;
    kakaoMinji = kakaoHaram + 1;
    haram = fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    minji = fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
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
                post("/trips/{t}/items", trip)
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
        patch("/trips/{t}/items/{id}", trip, id)
            .cookie(Sessions.login(mvc, kakaoUserId))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }
}
