package com.naneozim.favorite;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.Concurrent;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 자주 챙기는 짐 관리(S28 #451, F-02-08). 계정마다 따로이고 여행방의 짐과 이어지지 않는다
@IntegrationTest
class FavoriteItemApiTest {

  static final String PATH = "/me/favorite-items";
  static final AtomicLong IDS = new AtomicLong(4_510_000_000L);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  long kakaoId;
  long userId;
  Cookie me;
  long powerBank;

  @BeforeEach
  void login() throws Exception {
    kakaoId = IDS.incrementAndGet();
    me = Sessions.login(mvc, kakaoId);
    userId =
        jdbc.queryForObject("select id from app_user where kakao_user_id = ?", Long.class, kakaoId);
    powerBank = jdbc.queryForObject("select id from catalog_item where name = '보조배터리'", Long.class);
  }

  @Test
  @DisplayName("AC-2-11 여러 건을 저장하면 보낸 순서대로 결과를 주고, 목록은 최근에 저장한 것부터다")
  void 여러_건을_한_번에_저장한다() throws Exception {
    list(me).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());

    add(
            me,
            """
            {"clientRowId":"a","name":" 보조 배터리 "},
            {"clientRowId":"b","name":"수제 엽서","quantity":2,"weightG":350,"location":"ON_BODY"}
            """)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rows[0].clientRowId").value("a"))
        .andExpect(jsonPath("$.rows[0].result").value("CREATED"))
        .andExpect(jsonPath("$.rows[0].item.name").value("보조 배터리"))
        .andExpect(jsonPath("$.rows[0].item.quantity").value(1))
        .andExpect(jsonPath("$.rows[0].item.weightG").value(200))
        .andExpect(jsonPath("$.rows[0].item.weightEstimated").value(true))
        .andExpect(jsonPath("$.rows[0].item.location").isEmpty())
        .andExpect(jsonPath("$.rows[0].item.catalogItem.catalogItemId").value(powerBank))
        .andExpect(jsonPath("$.rows[0].item.catalogItem.name").value("보조배터리"))
        .andExpect(jsonPath("$.rows[1].clientRowId").value("b"))
        .andExpect(jsonPath("$.rows[1].item.quantity").value(2))
        .andExpect(jsonPath("$.rows[1].item.weightG").value(350))
        .andExpect(jsonPath("$.rows[1].item.weightEstimated").value(false))
        .andExpect(jsonPath("$.rows[1].item.location").value("ON_BODY"))
        .andExpect(jsonPath("$.rows[1].item.catalogItem").isEmpty());

    assertThat(names(me)).containsExactly("수제 엽서", "보조 배터리");
  }

  @Test
  @DisplayName("EX-2-02 이미 저장한 짐을 다시 저장하면 기존 값을 두고 그 짐을 준다")
  void 중복이면_기존_값을_둔다() throws Exception {
    long battery = saved("{\"clientRowId\":\"a\",\"name\":\"보조배터리\",\"quantity\":3}");
    long mug = saved("{\"clientRowId\":\"a\",\"name\":\"My 머그\",\"weightG\":300}");

    // 품목이 같으면 이름이 달라도, 품목이 없으면 띄어쓰기와 대소문자만 달라도 같은 짐이다
    add(
            me,
            """
            {"clientRowId":"a","name":"내 배터리","quantity":9,"catalogItemId":%d},
            {"clientRowId":"b","name":"my머그","weightG":1}
            """
                .formatted(powerBank))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rows[0].result").value("ALREADY_SAVED"))
        .andExpect(jsonPath("$.rows[0].item.id").value(battery))
        .andExpect(jsonPath("$.rows[0].item.name").value("보조배터리"))
        .andExpect(jsonPath("$.rows[0].item.quantity").value(3))
        .andExpect(jsonPath("$.rows[0].item.version").value(0))
        .andExpect(jsonPath("$.rows[1].result").value("ALREADY_SAVED"))
        .andExpect(jsonPath("$.rows[1].item.id").value(mug))
        .andExpect(jsonPath("$.rows[1].item.weightG").value(300));
    assertThat(count()).isEqualTo(2);
  }

  @Test
  void 한_요청_안에서_겹치면_앞의_행만_저장한다() throws Exception {
    add(
            me,
            """
            {"clientRowId":"a","name":"수제 엽서","quantity":1},
            {"clientRowId":"b","name":"수제엽서","quantity":2}
            """)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rows[0].result").value("CREATED"))
        .andExpect(jsonPath("$.rows[1].result").value("ALREADY_SAVED"))
        .andExpect(jsonPath("$.rows[1].item.quantity").value(1));
    assertThat(count()).isEqualTo(1);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"clientRowId\":\"b\",\"name\":\"  \"}",
        "{\"clientRowId\":\"b\",\"name\":\"\\u00a0\"}",
        "{\"clientRowId\":\"b\",\"name\":\"가\\u0000나\"}",
        "{\"clientRowId\":\"b\",\"name\":\"가나다라마바사아자차가나다라마바사아자차카\"}",
        "{\"clientRowId\":\"b\"}",
        "{\"name\":\"컵\"}",
        "{\"clientRowId\":\"a\",\"name\":\"컵\"}",
        "{\"clientRowId\":\"b\",\"name\":\"컵\",\"quantity\":0}",
        "{\"clientRowId\":\"b\",\"name\":\"컵\",\"weightG\":-1}",
        "{\"clientRowId\":\"b\",\"name\":\"컵\",\"location\":\"POCKET\"}",
        "{\"clientRowId\":\"b\",\"name\":\"컵\",\"catalogItemId\":987654321}",
        "{\"clientRowId\":\"b\",\"name\":\"컵\",\"conditions\":{\"containerMl\":0}}",
        "{\"clientRowId\":\"b\",\"name\":\"컵\",\"conditions\":{\"toolType\":\"HAMMER\"}}",
        "null"
      })
  void 한_행이라도_틀리면_400이고_아무것도_저장하지_않는다(String bad) throws Exception {
    add(me, "{\"clientRowId\":\"a\",\"name\":\"수제 엽서\"}," + bad)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    assertThat(count()).isZero();
  }

  @Test
  void 한_번에_1건부터_50건까지_받는다() throws Exception {
    add(me, "").andExpect(status().isBadRequest());
    send(me, post(PATH), "{}").andExpect(status().isBadRequest());
    add(me, rows(51)).andExpect(status().isBadRequest());
    assertThat(count()).isZero();
    add(me, rows(50)).andExpect(status().isOk());
    assertThat(count()).isEqualTo(50);
  }

  @Test
  @DisplayName("AC-2-11 보낸 값만 바꾸고 version을 올린다. 위치는 null로 비운다")
  void 보낸_값만_바꾼다() throws Exception {
    long id =
        saved("{\"clientRowId\":\"a\",\"name\":\"수제 엽서\",\"weightG\":350,\"location\":\"CABIN\"}");

    update(me, id, "{\"version\":0,\"quantity\":2}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.quantity").value(2))
        .andExpect(jsonPath("$.name").value("수제 엽서"))
        .andExpect(jsonPath("$.weightG").value(350))
        .andExpect(jsonPath("$.location").value("CABIN"))
        .andExpect(jsonPath("$.version").value(1));
    update(me, id, "{\"version\":1,\"location\":null,\"weightG\":400}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.location").isEmpty())
        .andExpect(jsonPath("$.weightG").value(400))
        .andExpect(jsonPath("$.version").value(2));
    // 바뀐 값이 없으면 version이 그대로다
    update(me, id, "{\"version\":2,\"quantity\":2,\"name\":\"수제 엽서\"}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(2));
  }

  @Test
  void 이름을_바꾸면_품목과_예상_무게를_다시_찾고_직접_넣은_무게는_둔다() throws Exception {
    long id = saved("{\"clientRowId\":\"a\",\"name\":\"수제 엽서\"}");

    update(me, id, "{\"version\":0,\"name\":\"보조배터리\"}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.catalogItem.catalogItemId").value(powerBank))
        .andExpect(jsonPath("$.weightG").value(200))
        .andExpect(jsonPath("$.weightEstimated").value(true));
    update(me, id, "{\"version\":1,\"weightG\":250}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.weightEstimated").value(false));
    update(me, id, "{\"version\":2,\"name\":\"머그\"}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.catalogItem").isEmpty())
        .andExpect(jsonPath("$.weightG").value(250));
    // 고른 품목은 이름을 그대로 두고 품목만 바꾼다
    update(me, id, "{\"version\":3,\"catalogItemId\":" + powerBank + "}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("머그"))
        .andExpect(jsonPath("$.catalogItem.catalogItemId").value(powerBank));
    // 바뀐 키로 중복을 본다
    add(me, "{\"clientRowId\":\"a\",\"name\":\"보조배터리\"}")
        .andExpect(jsonPath("$.rows[0].result").value("ALREADY_SAVED"));
    add(me, "{\"clientRowId\":\"a\",\"name\":\"수제 엽서\"}")
        .andExpect(jsonPath("$.rows[0].result").value("CREATED"));
  }

  @Test
  @DisplayName("PRD 4장 10번 추가 조건을 저장해 돌려주고, 이미 저장한 짐의 조건은 바꾸지 않는다")
  void 추가_조건을_저장한다() throws Exception {
    add(
            me,
            """
            {"clientRowId":"a","name":"보조배터리","conditions":{"batteryMah":10000,"batteryVoltage":3.70}},
            {"clientRowId":"b","name":"수제 엽서","conditions":{}},
            {"clientRowId":"c","name":"머그","conditions":null},
            {"clientRowId":"d","name":"접시"}
            """)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rows[0].item.conditions.batteryMah").value(10000))
        .andExpect(jsonPath("$.rows[0].item.conditions.batteryVoltage").value(3.7))
        .andExpect(jsonPath("$.rows[0].item.conditions.batteryWh").isEmpty())
        .andExpect(jsonPath("$.rows[1].item.conditions").isEmpty())
        .andExpect(jsonPath("$.rows[2].item.conditions").isEmpty())
        .andExpect(jsonPath("$.rows[3].item.conditions").isEmpty());
    add(me, "{\"clientRowId\":\"a\",\"name\":\"보조배터리\",\"conditions\":{\"batteryWh\":99}}")
        .andExpect(jsonPath("$.rows[0].result").value("ALREADY_SAVED"))
        .andExpect(jsonPath("$.rows[0].item.conditions.batteryWh").isEmpty());

    list(me)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[3].conditions.batteryMah").value(10000));
    assertThat(
            jdbc.queryForObject(
                "select count(*) from favorite_item where user_id = ? and conditions is not null",
                Long.class,
                userId))
        .isEqualTo(1);
  }

  @Test
  @DisplayName("조건을 보내지 않는 이전 앱의 수정은 조건을 두고, 보내면 통째로 바꾸고, 빈 객체면 비운다")
  void 추가_조건을_고친다() throws Exception {
    long id =
        saved(
            "{\"clientRowId\":\"a\",\"name\":\"보조배터리\",\"conditions\":{\"batteryWh\":37,\"aerosol\":false}}");

    update(me, id, "{\"version\":0,\"quantity\":2}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.conditions.batteryWh").value(37));
    update(me, id, "{\"version\":1,\"conditions\":null,\"weightG\":250}")
        .andExpect(jsonPath("$.conditions.batteryWh").value(37))
        .andExpect(jsonPath("$.version").value(2));
    // 표기만 다른 같은 값이면 version이 그대로다
    update(me, id, "{\"version\":2,\"conditions\":{\"batteryWh\":37.0,\"aerosol\":false}}")
        .andExpect(jsonPath("$.version").value(2));
    update(me, id, "{\"version\":2,\"conditions\":{\"batteryWh\":20}}")
        .andExpect(jsonPath("$.conditions.batteryWh").value(20))
        .andExpect(jsonPath("$.conditions.aerosol").isEmpty())
        .andExpect(jsonPath("$.version").value(3));
    update(me, id, "{\"version\":2,\"conditions\":{\"batteryWh\":1}}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.latest.conditions.batteryWh").value(20));
    update(me, id, "{\"version\":3,\"conditions\":{}}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.conditions").isEmpty())
        .andExpect(jsonPath("$.version").value(4));
  }

  @Test
  @DisplayName("다른 품목이 되면 조건을 비우고, 같은 품목이면 이름이 달라도 둔다")
  void 다른_품목이_되면_조건을_비운다() throws Exception {
    long id = saved("{\"clientRowId\":\"a\",\"name\":\"보조배터리\",\"conditions\":{\"batteryWh\":37}}");

    update(me, id, "{\"version\":0,\"name\":\"내 배터리\",\"catalogItemId\":" + powerBank + "}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.conditions.batteryWh").value(37));
    update(me, id, "{\"version\":1,\"name\":\"수제 엽서\"}")
        .andExpect(jsonPath("$.catalogItem").isEmpty())
        .andExpect(jsonPath("$.conditions").isEmpty());
    // 새 품목의 조건을 함께 보내면 그 값을 쓴다
    update(me, id, "{\"version\":2,\"name\":\"보조배터리\",\"conditions\":{\"batteryWh\":50}}")
        .andExpect(jsonPath("$.conditions.batteryWh").value(50));
    update(me, id, "{\"version\":3,\"name\":\"수제 엽서\",\"conditions\":{\"containerMl\":80}}")
        .andExpect(jsonPath("$.conditions.containerMl").value(80));
    // 품목이 없는 짐은 이름이 바뀌면 다른 짐이다(짐 수정과 같다)
    update(me, id, "{\"version\":4,\"name\":\"수제 카드\"}")
        .andExpect(jsonPath("$.conditions").isEmpty());
  }

  @Test
  void 지금과_같은_품목을_다시_보내면_예상_무게와_version이_그대로다() throws Exception {
    long id = saved("{\"clientRowId\":\"a\",\"name\":\"보조배터리\"}");
    // 저장한 뒤 품목 사전의 예상 무게가 바뀐 경우
    jdbc.update("update favorite_item set weight_g = 180 where id = ?", id);

    update(me, id, "{\"version\":0,\"catalogItemId\":" + powerBank + "}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.weightG").value(180))
        .andExpect(jsonPath("$.version").value(0));
  }

  @Test
  void 이미_있는_짐의_이름으로는_바꿀_수_없다() throws Exception {
    saved("{\"clientRowId\":\"a\",\"name\":\"수제 엽서\"}");
    long id = saved("{\"clientRowId\":\"a\",\"name\":\"머그\"}");

    update(me, id, "{\"version\":0,\"name\":\"수제엽서\",\"quantity\":5}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.message").value("이미 자주 챙기는 짐에 있어요."));

    assertThat(row(id)).isEqualTo("머그 1 0");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"quantity\":2}",
        "{\"version\":0,\"quantity\":0}",
        "{\"version\":0,\"weightG\":-1}",
        "{\"version\":0,\"name\":\" \"}",
        "{\"version\":0,\"name\":\"가\\u0000나\"}",
        "{\"version\":0,\"location\":\"POCKET\"}",
        "{\"version\":0,\"catalogItemId\":987654321}",
        "{\"version\":0,\"conditions\":{\"batteryWh\":1.234}}"
      })
  void 틀린_수정은_400이고_바뀌지_않는다(String bad) throws Exception {
    long id = saved("{\"clientRowId\":\"a\",\"name\":\"머그\"}");
    update(me, id, bad)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    assertThat(row(id)).isEqualTo("머그 1 0");
  }

  @Test
  void 늦게_저장한_수정은_409와_지금_값을_받는다() throws Exception {
    long id = saved("{\"clientRowId\":\"a\",\"name\":\"머그\"}");
    update(me, id, "{\"version\":0,\"quantity\":2}").andExpect(status().isOk());

    update(me, id, "{\"version\":0,\"quantity\":3}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("ITEM_VERSION_CONFLICT"))
        .andExpect(jsonPath("$.message").value("다른 기기에서 먼저 바꿨어요."))
        .andExpect(jsonPath("$.latest.id").value(id))
        .andExpect(jsonPath("$.latest.quantity").value(2))
        .andExpect(jsonPath("$.latest.version").value(1));
  }

  @Test
  @DisplayName("남의 목록은 보이지 않고, 수정과 삭제의 응답은 없는 ID일 때와 같다")
  void 남의_목록은_있는지도_드러나지_않는다() throws Exception {
    long id =
        saved("{\"clientRowId\":\"a\",\"name\":\"표식 짐\",\"conditions\":{\"containerMl\":7331}}");
    Cookie other = Sessions.login(mvc, IDS.incrementAndGet());
    long missing = 9_000_000_000L;

    assertThat(body(list(other))).doesNotContain("표식 짐", "7331");
    // 옛 version, 틀린 품목, 겹치는 이름처럼 다른 오류가 날 요청도 404가 먼저다
    for (String change :
        List.of(
            "{\"version\":0,\"quantity\":2}",
            "{\"version\":7,\"quantity\":2}",
            "{\"version\":0,\"catalogItemId\":987654321}")) {
      String theirs = body(update(other, id, change).andExpect(status().isNotFound()));
      assertThat(theirs)
          .isEqualTo(body(update(other, missing, change).andExpect(status().isNotFound())))
          .contains("ITEM_NOT_FOUND");
    }
    assertThat(body(remove(other, id).andExpect(status().isNotFound())))
        .isEqualTo(body(remove(other, missing).andExpect(status().isNotFound())));
    // 같은 이름을 저장해도 남이 이미 저장했는지 알 수 없다
    add(other, "{\"clientRowId\":\"a\",\"name\":\"표식 짐\"}")
        .andExpect(jsonPath("$.rows[0].result").value("CREATED"))
        .andExpect(jsonPath("$.rows[0].item.conditions").isEmpty());
    assertThat(row(id)).isEqualTo("표식 짐 1 0");
  }

  @Test
  @DisplayName("AC-2-12 저장한 짐을 고치고 지워도 여행방의 같은 짐은 그대로다")
  void 지워도_여행의_짐은_그대로다() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    long trip = fixtures.trip();
    fixtures.member(trip, userId, "하람", null);
    send(
            me,
            post("/trips/{t}/items", publicId(trip)),
            "{\"category\":\"PERSONAL\",\"name\":\"머그\",\"quantity\":4}")
        .andExpect(status().isCreated());
    String before = tripItems(trip);
    long id = saved("{\"clientRowId\":\"a\",\"name\":\"머그\"}");

    update(me, id, "{\"version\":0,\"quantity\":2}").andExpect(status().isOk());
    remove(me, id).andExpect(status().isNoContent());

    assertThat(tripItems(trip)).isEqualTo(before).contains("머그");
    assertThat(count()).isZero();
    remove(me, id).andExpect(status().isNotFound());
    add(me, "{\"clientRowId\":\"a\",\"name\":\"머그\"}")
        .andExpect(jsonPath("$.rows[0].result").value("CREATED"));
  }

  @Test
  @DisplayName("EX-2-09 두 기기에서 같은 짐들을 순서만 바꿔 동시에 저장해도 하나씩만 남고 교착하지 않는다")
  void 동시에_저장하면_하나만_남는다() throws Exception {
    Cookie phone = Sessions.login(mvc, kakaoId);
    for (int round = 0; round < 20; round++) {
      jdbc.update("delete from favorite_item where user_id = ?", userId);
      List<String> rows = new ArrayList<>();
      for (int i = 0; i < 10; i++) {
        rows.add("{\"clientRowId\":\"" + i + "\",\"name\":\"동시 짐 " + i + "\"}");
      }
      String forward = String.join(",", rows);
      Collections.reverse(rows);
      String backward = String.join(",", rows);

      List<String> bodies =
          Concurrent.atOnce(
              List.<Callable<String>>of(
                  () -> body(add(me, forward).andExpect(status().isOk())),
                  () -> body(add(phone, backward).andExpect(status().isOk()))));

      List<String> results = new ArrayList<>();
      bodies.forEach(b -> results.addAll(JsonPath.read(b, "$.rows[*].result")));
      assertThat(results).filteredOn("CREATED"::equals).hasSize(10);
      assertThat(results).filteredOn("ALREADY_SAVED"::equals).hasSize(10);
      assertThat(count()).isEqualTo(10);
    }
  }

  @Test
  void 같은_짐을_동시에_고치면_한쪽만_성공하고_다른_쪽은_409다() throws Exception {
    Cookie phone = Sessions.login(mvc, kakaoId);
    long id = saved("{\"clientRowId\":\"a\",\"name\":\"머그\"}");
    for (int round = 0; round < 20; round++) {
      int version = round;
      List<Integer> statuses =
          Concurrent.atOnce(
              List.<Callable<Integer>>of(
                  () -> updateQuantity(me, id, version, 100 + version),
                  () -> updateQuantity(phone, id, version, 200 + version)));
      assertThat(statuses).containsExactlyInAnyOrder(200, 409);
    }
  }

  @Test
  @DisplayName("같은 이름으로 바꾸기 둘과 저장이 겹쳐도 그 이름은 하나고 500이 없다")
  void 이름을_바꾸는_중에_같은_짐을_저장해도_하나만_남는다() throws Exception {
    Cookie phone = Sessions.login(mvc, kakaoId);
    for (int round = 0; round < 20; round++) {
      jdbc.update("delete from favorite_item where user_id = ?", userId);
      long mug = saved("{\"clientRowId\":\"a\",\"name\":\"머그\"}");
      long bag = saved("{\"clientRowId\":\"a\",\"name\":\"합성 주머니\"}");
      String rename = "{\"version\":0,\"name\":\"수제 엽서\"}";

      List<Integer> statuses =
          Concurrent.atOnce(
              List.<Callable<Integer>>of(
                  () -> update(me, mug, rename).andReturn().getResponse().getStatus(),
                  () -> update(phone, bag, rename).andReturn().getResponse().getStatus(),
                  () ->
                      add(phone, "{\"clientRowId\":\"a\",\"name\":\"수제엽서\"}")
                          .andReturn()
                          .getResponse()
                          .getStatus()));

      assertThat(statuses.subList(0, 2)).isSubsetOf(200, 400);
      assertThat(statuses.get(2)).isEqualTo(200);
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from favorite_item where user_id = ? and identity_key = 'n:수제엽서'",
                  Long.class,
                  userId))
          .isEqualTo(1);
    }
  }

  @Test
  void 로그인이_없으면_401이고_CSRF_토큰이_없으면_403이다() throws Exception {
    String rows = "{\"rows\":[{\"clientRowId\":\"a\",\"name\":\"머그\"}]}";
    mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
    mvc.perform(json(post(PATH).with(csrf()), rows)).andExpect(status().isUnauthorized());
    mvc.perform(json(patch(PATH + "/1").with(csrf()), "{\"version\":0}"))
        .andExpect(status().isUnauthorized());
    mvc.perform(delete(PATH + "/1").with(csrf())).andExpect(status().isUnauthorized());
    mvc.perform(json(post(PATH).cookie(me), rows)).andExpect(status().isForbidden());
    mvc.perform(json(patch(PATH + "/1").cookie(me), "{\"version\":0}"))
        .andExpect(status().isForbidden());
    mvc.perform(delete(PATH + "/1").cookie(me)).andExpect(status().isForbidden());
  }

  @Test
  void 지워진_계정의_세션으로는_모두_401이다() throws Exception {
    long id = saved("{\"clientRowId\":\"a\",\"name\":\"머그\"}");
    jdbc.update("delete from app_user where id = ?", userId);

    list(me).andExpect(status().isUnauthorized());
    add(me, "{\"clientRowId\":\"a\",\"name\":\"머그\"}").andExpect(status().isUnauthorized());
    update(me, id, "{\"version\":0}").andExpect(status().isUnauthorized());
    remove(me, id).andExpect(status().isUnauthorized());
    assertThat(count()).isZero();
  }

  private int updateQuantity(Cookie who, long id, int version, int quantity) throws Exception {
    return update(who, id, "{\"version\":%d,\"quantity\":%d}".formatted(version, quantity))
        .andReturn()
        .getResponse()
        .getStatus();
  }

  private static String rows(int count) {
    return IntStream.range(0, count)
        .mapToObj(i -> "{\"clientRowId\":\"%d\",\"name\":\"짐 %d\"}".formatted(i, i))
        .collect(Collectors.joining(","));
  }

  private long saved(String row) throws Exception {
    return ((Number) JsonPath.read(body(add(me, row)), "$.rows[0].item.id")).longValue();
  }

  private ResultActions list(Cookie who) throws Exception {
    return mvc.perform(get(PATH).cookie(who));
  }

  private ResultActions add(Cookie who, String rows) throws Exception {
    return send(who, post(PATH), "{\"rows\":[" + rows + "]}");
  }

  private ResultActions update(Cookie who, long id, String body) throws Exception {
    return send(who, patch(PATH + "/{id}", id), body);
  }

  private ResultActions remove(Cookie who, long id) throws Exception {
    return mvc.perform(delete(PATH + "/{id}", id).cookie(who).with(csrf()));
  }

  private ResultActions send(Cookie who, MockHttpServletRequestBuilder request, String body)
      throws Exception {
    return mvc.perform(json(request.cookie(who).with(csrf()), body));
  }

  private static MockHttpServletRequestBuilder json(
      MockHttpServletRequestBuilder request, String body) {
    return request.contentType(MediaType.APPLICATION_JSON).content(body);
  }

  private static String body(ResultActions result) throws Exception {
    MockHttpServletResponse response = result.andReturn().getResponse();
    return response.getContentAsString(StandardCharsets.UTF_8);
  }

  private List<String> names(Cookie who) throws Exception {
    return JsonPath.read(body(list(who)), "$.items[*].name");
  }

  private long count() {
    return jdbc.queryForObject(
        "select count(*) from favorite_item where user_id = ?", Long.class, userId);
  }

  private String row(long id) {
    return jdbc.queryForObject(
        "select name || ' ' || quantity || ' ' || version from favorite_item where id = ?",
        String.class,
        id);
  }

  private String tripItems(long trip) {
    return jdbc.queryForObject(
        "select string_agg(i::text, chr(10) order by i.id) from item i where trip_id = ?",
        String.class,
        trip);
  }
}
