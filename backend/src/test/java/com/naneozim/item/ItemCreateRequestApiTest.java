package com.naneozim.item;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.Concurrent;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 짐 추가의 재전송 보호: 같은 Idempotency-Key로는 짐이 하나만 생긴다 (api.md 짐, S25 #442)
@IntegrationTest
class ItemCreateRequestApiTest {

  private static final AtomicLong KAKAO = new AtomicLong(4_421_000_000L);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  long trip;
  Cookie haram;
  Cookie minji;
  String key;

  @BeforeEach
  void setUp() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    long kakaoHaram = KAKAO.incrementAndGet();
    long kakaoMinji = KAKAO.incrementAndGet();
    fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
    haram = Sessions.login(mvc, kakaoHaram);
    minji = Sessions.login(mvc, kakaoMinji);
    key = UUID.randomUUID().toString();
  }

  @ParameterizedTest
  @ValueSource(strings = {"PERSONAL", "SHARED", "REQUIRED"})
  void 같은_요청을_다시_보내면_처음_만든_짐의_지금_값을_200으로_준다(String category) throws Exception {
    String body = item(category, "보조배터리", ",\"conditions\":{\"batteryWh\":37.0}");
    long id = id(add(haram, key, body).andExpect(status().isCreated()));
    mvc.perform(
            patch("/trips/{t}/items/{i}", publicId(trip), id)
                .cookie(haram)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0,\"quantity\":2}"))
        .andExpect(status().isOk());

    add(haram, key, body.replace("37.0", "37"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(id))
        .andExpect(jsonPath("$.quantity").value(2));
    assertThat(count()).isOne();
  }

  @Test
  void 같은_키에_다른_본문이면_409이고_만들지_않는다() throws Exception {
    add(haram, key, item("PERSONAL", "칫솔", "")).andExpect(status().isCreated());
    String body =
        add(haram, key, item("PERSONAL", "칫솔", ",\"quantity\":2"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(body).doesNotContain("latest");
    assertThat(count()).isOne();
  }

  @Test
  void 만든_짐을_지웠으면_다시_만들지_않고_404다() throws Exception {
    String body = item("PERSONAL", "칫솔", "");
    long id = id(add(haram, key, body));
    mvc.perform(delete("/trips/{t}/items/{i}", publicId(trip), id).cookie(haram).with(csrf()))
        .andExpect(status().isNoContent());
    add(haram, key, body)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("ITEM_NOT_FOUND"));
    assertThat(count()).isZero();
  }

  @Test
  void 키가_없거나_다르거나_멤버가_다르면_따로_만든다() throws Exception {
    String body = item("PERSONAL", "칫솔", "");
    add(haram, null, body).andExpect(status().isCreated());
    add(haram, null, body).andExpect(status().isCreated());
    add(haram, key, body).andExpect(status().isCreated());
    add(haram, UUID.randomUUID().toString(), body).andExpect(status().isCreated());
    add(minji, key, body).andExpect(status().isCreated());
    assertThat(count()).isEqualTo(5);
  }

  @Test
  void 실패한_요청은_같은_키로_다시_보낼_수_있다() throws Exception {
    baggage("{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":15000}");
    String body = item("PERSONAL", "부탄가스", "");
    add(haram, key, body).andExpect(status().isConflict());
    baggage("{\"noFlight\":true}");
    add(haram, key, body).andExpect(status().isCreated());
  }

  @Test
  void 키가_UUID가_아니면_400이다() throws Exception {
    // 명세에 없는 요청이라 계약 검사는 응답만 본다
    add(haram, "한번만", item("PERSONAL", "칫솔", ""))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    assertThat(count()).isZero();
  }

  @ParameterizedTest
  @ValueSource(strings = {"PERSONAL", "SHARED", "REQUIRED"})
  void 같은_요청을_동시에_보내도_짐은_하나다(String category) throws Exception {
    Callable<MockHttpServletResponse> send =
        () -> add(haram, key, item(category, "칫솔", "")).andReturn().getResponse();
    List<MockHttpServletResponse> responses = Concurrent.atOnce(Collections.nCopies(5, send));
    assertThat(responses.stream().map(MockHttpServletResponse::getStatus).sorted())
        .containsExactly(200, 200, 200, 200, 201);
    List<Object> ids = new ArrayList<>();
    for (MockHttpServletResponse response : responses) {
      ids.add(JsonPath.read(response.getContentAsString(), "$.id"));
    }
    assertThat(ids.stream().distinct()).hasSize(1);
    assertThat(count()).isOne();
  }

  private static String item(String category, String name, String more) {
    return "{\"category\":\"%s\",\"name\":\"%s\"".formatted(category, name) + more + "}";
  }

  private static long id(ResultActions result) throws Exception {
    return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id"))
        .longValue();
  }

  private ResultActions add(Cookie who, String key, String body) throws Exception {
    var request =
        post("/trips/{t}/items", publicId(trip))
            .cookie(who)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body);
    return mvc.perform(key == null ? request : request.header("Idempotency-Key", key));
  }

  private void baggage(String body) throws Exception {
    mvc.perform(
            put("/trips/{t}/me/baggage", publicId(trip))
                .cookie(haram)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isOk());
  }

  private long count() {
    return jdbc.queryForObject("select count(*) from item where trip_id = ?", Long.class, trip);
  }
}
