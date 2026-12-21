package com.naneozim.baggage;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import java.sql.Timestamp;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 수하물 허용량 직접 입력 (api.md 수하물·확정·반입 검사, S18, NT56). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class BaggageApiTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  TripFixtures fixtures;
  long trip;
  long haram;
  long kakaoHaram;

  @BeforeEach
  void setUp() {
    fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    kakaoHaram = 70_000 + trip * 10 + 1;
    haram = fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
  }

  @Test
  @DisplayName("NT56 기내 7kg, 위탁 15kg, 가방 무게를 비우고 저장하면 가방 무게는 0kg")
  void 허용량을_저장하고_가방_무게가_없으면_0이다() throws Exception {
    save(kakaoHaram, "{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":15000}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.noFlight").value(false))
        .andExpect(jsonPath("$.cabinAllowanceG").value(7000))
        .andExpect(jsonPath("$.checkedAllowanceG").value(15000))
        .andExpect(jsonPath("$.bagWeightG").value(0));
    assertThat(row()).containsEntry("cabin_allowance_g", 7000).containsEntry("bag_weight_g", 0);
  }

  @Test
  void 다시_저장하면_값을_덮어쓴다() throws Exception {
    save(kakaoHaram, "{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":15000}");
    save(
            kakaoHaram,
            "{\"noFlight\":false,\"cabinAllowanceG\":10000,\"checkedAllowanceG\":0,\"bagWeightG\":3500}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.cabinAllowanceG").value(10000))
        .andExpect(jsonPath("$.checkedAllowanceG").value(0))
        .andExpect(jsonPath("$.bagWeightG").value(3500));
    assertThat(rows()).isEqualTo(1);
    assertThat(row()).containsEntry("checked_allowance_g", 0);
  }

  @Test
  void 항공편_없음이면_허용량은_보내도_비운다() throws Exception {
    save(
            kakaoHaram,
            "{\"noFlight\":true,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":15000,\"bagWeightG\":0}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.noFlight").value(true))
        .andExpect(jsonPath("$.cabinAllowanceG").isEmpty())
        .andExpect(jsonPath("$.checkedAllowanceG").isEmpty());
    assertThat(row()).containsEntry("no_flight", true).containsEntry("cabin_allowance_g", null);
  }

  @Test
  void 항공편이_있는데_허용량이_하나라도_없으면_400이다() throws Exception {
    save(kakaoHaram, "{\"noFlight\":false,\"cabinAllowanceG\":7000}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    save(kakaoHaram, "{\"noFlight\":false,\"checkedAllowanceG\":7000}")
        .andExpect(status().isBadRequest());
    save(kakaoHaram, "{\"cabinAllowanceG\":7000,\"checkedAllowanceG\":7000}")
        .andExpect(status().isBadRequest());
    assertThat(rows()).isZero();
  }

  @Test
  void 범위를_벗어나면_400이다() throws Exception {
    save(kakaoHaram, "{\"noFlight\":false,\"cabinAllowanceG\":100001,\"checkedAllowanceG\":0}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    save(kakaoHaram, "{\"noFlight\":false,\"cabinAllowanceG\":0,\"checkedAllowanceG\":-1}")
        .andExpect(status().isBadRequest());
    save(kakaoHaram, "{\"noFlight\":true,\"bagWeightG\":100001}")
        .andExpect(status().isBadRequest());
    assertThat(rows()).isZero();
  }

  @Test
  void 멤버가_아니면_없는_방과_같은_404다() throws Exception {
    long other = fixtures.trip();
    mvc.perform(
            put("/trips/{t}/me/baggage", publicId(other))
                .cookie(Sessions.login(mvc, kakaoHaram))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"noFlight\":true}"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
  }

  @Test
  void 나간_멤버도_없는_방과_같은_404다() throws Exception {
    jdbc.update("update member set left_at = now() where id = ?", haram);
    save(kakaoHaram, "{\"noFlight\":true}")
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
    assertThat(rows()).isZero();
  }

  @Test
  void 로그인하지_않으면_401이다() throws Exception {
    mvc.perform(
            put("/trips/{t}/me/baggage", publicId(trip))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"noFlight\":true}"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  @DisplayName("NT23 확정한 뒤 허용량을 바꾸거나 항공편 없음으로 바꾸면 확정이 풀린다")
  void 값이_바뀌면_확정이_풀린다() throws Exception {
    save(kakaoHaram, "{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":15000}");
    confirm();
    save(kakaoHaram, "{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":20000}");
    assertThat(confirmedAt()).isNull();

    confirm();
    save(kakaoHaram, "{\"noFlight\":true}");
    assertThat(confirmedAt()).isNull();
  }

  @Test
  void 같은_값을_다시_저장하면_확정은_그대로다() throws Exception {
    save(
        kakaoHaram,
        "{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":15000,\"bagWeightG\":0}");
    confirm();
    save(kakaoHaram, "{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":15000}")
        .andExpect(status().isOk());
    assertThat(confirmedAt()).isNotNull();
  }

  @Test
  void 다른_멤버의_확정은_건드리지_않는다() throws Exception {
    long kakaoMinji = kakaoHaram + 1;
    long minji = fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
    jdbc.update("update member set confirmed_at = now() where id = ?", minji);
    save(kakaoHaram, "{\"noFlight\":true}");
    assertThat(
            jdbc.queryForObject(
                "select confirmed_at from member where id = ?", Timestamp.class, minji))
        .isNotNull();
  }

  private ResultActions save(long kakaoUserId, String body) throws Exception {
    return mvc.perform(
        put("/trips/{t}/me/baggage", publicId(trip))
            .cookie(Sessions.login(mvc, kakaoUserId))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private void confirm() {
    jdbc.update("update member set confirmed_at = now() where id = ?", haram);
  }

  private Timestamp confirmedAt() {
    return jdbc.queryForObject(
        "select confirmed_at from member where id = ?", Timestamp.class, haram);
  }

  private Map<String, Object> row() {
    return jdbc.queryForMap("select * from member_baggage where member_id = ?", haram);
  }

  private int rows() {
    return jdbc.queryForObject(
        "select count(*) from member_baggage where member_id = ?", Integer.class, haram);
  }
}
