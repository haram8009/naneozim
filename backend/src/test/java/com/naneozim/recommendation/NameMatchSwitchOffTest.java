package com.naneozim.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.FakeResponsesClient;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

// 이름 매칭 끄기(AI_TEXTENABLED=false, #733). 화면이 쓰는 분석은 ItemAnalysisSwitchOffTest가 본다. 여행지 추천과 직접 추가는
// 그대로다
@IntegrationTest
@TestPropertySource(properties = "ai.text-enabled=false")
class NameMatchSwitchOffTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(1_000_264_500);
  private static final LocalDate JUNE =
      LocalDate.of(LocalDate.now(ZoneId.of("Asia/Seoul")).getYear() + 1, 6, 10);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired FakeResponsesClient fake;

  Cookie session;
  long tripId;

  @BeforeEach
  void setUp() throws Exception {
    fake.reset();
    jdbc.update("delete from catalog_suggestion");
    jdbc.update(
        "delete from destination_profile where source = 'GENERATED'"
            + " and destination_key = '가상섬'");
    TripFixtures fixtures = new TripFixtures(jdbc);
    tripId = fixtures.trip();
    long kakao = KAKAO_IDS.incrementAndGet();
    long memberId = fixtures.member(tripId, fixtures.user(kakao), "하람", Instant.now());
    jdbc.update(
        "insert into member_baggage(member_id, no_flight, cabin_allowance_g, checked_allowance_g,"
            + " bag_weight_g, updated_at) values (?, false, 10000, 20000, 0, now())",
        memberId);
    session = Sessions.login(mvc, kakao);
  }

  @ParameterizedTest
  @ValueSource(strings = {"배터리", "보조배터리"})
  void 이름_매칭을_끄면_별칭이_있는_이름도_OFF이고_모델을_부르지_않는다(String name) throws Exception {
    fake.respondWith("{\"ids\":[]}");

    mvc.perform(
            post("/trips/{t}/catalog-suggestions", TripFixtures.publicId(tripId))
                .cookie(session)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"%s\",\"externalProcessing\":true}".formatted(name)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("OFF"))
        .andExpect(jsonPath("$.candidates").isEmpty());
    assertThat(fake.calls()).isEmpty();
  }

  @Test
  void 이름_매칭을_꺼도_짐을_직접_넣고_확정한다() throws Exception {
    mvc.perform(
            post("/trips/{t}/items", TripFixtures.publicId(tripId))
                .cookie(session)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"category\":\"PERSONAL\",\"name\":\"가상짐\",\"quantity\":1,\"weightG\":100,\"location\":\"CHECKED\"}"))
        .andExpect(status().isCreated());
    // 사전에 없는 이름은 '확인 필요'라 화면처럼 경고를 본 뒤 확정한다
    String mine =
        mvc.perform(get("/trips/{t}/me/items", TripFixtures.publicId(tripId)).cookie(session))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String warning = JsonPath.read(mine, "$.warningVersion");
    mvc.perform(
            post("/trips/{t}/me/confirmation", TripFixtures.publicId(tripId))
                .cookie(session)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"warningVersion\":\"%s\"}".formatted(warning)))
        .andExpect(status().isOk());
    assertThat(fake.calls()).isEmpty();
  }

  @Test
  void 이름_매칭을_꺼도_여행지_추천은_모델을_부른다() throws Exception {
    fake.respondWith("{\"known\":true,\"destinationTags\":[],\"monthTags\":[\"MOSQUITO\"]}");

    mvc.perform(
            post("/packing-suggestions")
                .cookie(session)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"destination\":\"가상섬\",\"route\":\"INTERNATIONAL\",\"startDate\":\"%s\",\"endDate\":\"%s\"}"
                        .formatted(JUNE, JUNE.plusDays(2))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("READY"));
    assertThat(fake.calls()).hasSize(1);
  }
}
