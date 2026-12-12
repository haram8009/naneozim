package com.naneozim.expense;

import static com.naneozim.expense.ExpenseCreateApiTest.body;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 경비 목록의 정산(S13, api.md 경비·정산, NT44, NT47). 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class ExpenseSettlementApiTest {

  // 이 테스트만 쓰는 카카오 ID 범위
  static final long KAKAO_HARAM = 1_600_000_001L;
  static final long KAKAO_MINJI = 1_600_000_002L;
  static final long KAKAO_JUNHO = 1_600_000_003L;
  static final long KAKAO_SEOYEON = 1_600_000_004L;

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  TripFixtures fixtures;
  long trip;
  long haram;
  long minji;
  long junho;

  @BeforeEach
  void setUp() {
    fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    haram = fixtures.member(trip, fixtures.user(KAKAO_HARAM), "하람", null);
    minji = fixtures.member(trip, fixtures.user(KAKAO_MINJI), "민지", null);
    junho = fixtures.member(trip, fixtures.user(KAKAO_JUNHO), "준호", null);
    jdbc.update("update trip set host_member_id = ? where id = ?", haram, trip);
  }

  @Test
  @DisplayName("NT44 하람이 낸 100,000원을 3명이 나누면 민지·준호가 하람에게 33,333원씩")
  void 경비_목록에_멤버별_정산과_송금이_있다() throws Exception {
    create(KAKAO_HARAM, body("숙소", 100_000, haram, haram, minji, junho));

    list(KAKAO_MINJI)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settlement.members.length()").value(3))
        .andExpect(jsonPath("$.settlement.members[0].memberId").value(haram))
        .andExpect(jsonPath("$.settlement.members[0].paidWon").value(100_000))
        .andExpect(jsonPath("$.settlement.members[0].owedWon").value(33_334))
        .andExpect(jsonPath("$.settlement.members[0].balanceWon").value(66_666))
        .andExpect(jsonPath("$.settlement.members[1].memberId").value(minji))
        .andExpect(jsonPath("$.settlement.members[1].owedWon").value(33_333))
        .andExpect(jsonPath("$.settlement.members[1].balanceWon").value(-33_333))
        .andExpect(jsonPath("$.settlement.transfers.length()").value(2))
        .andExpect(jsonPath("$.settlement.transfers[0].fromMemberId").value(minji))
        .andExpect(jsonPath("$.settlement.transfers[0].toMemberId").value(haram))
        .andExpect(jsonPath("$.settlement.transfers[0].amountWon").value(33_333))
        .andExpect(jsonPath("$.settlement.transfers[1].fromMemberId").value(junho));
  }

  @Test
  @DisplayName("NT47 지출이 없으면 멤버마다 0원이고 송금할 것이 없다")
  void 지출이_없으면_송금이_없다() throws Exception {
    list(KAKAO_HARAM)
        .andExpect(jsonPath("$.settlement.members.length()").value(3))
        .andExpect(jsonPath("$.settlement.members[2].balanceWon").value(0))
        .andExpect(jsonPath("$.settlement.transfers.length()").value(0));
  }

  @Test
  void 나간_멤버도_지출에_있으면_정산에_남는다() throws Exception {
    long seoyeon = fixtures.member(trip, fixtures.user(KAKAO_SEOYEON), "서연", null);
    create(KAKAO_HARAM, body("저녁", 40_000, seoyeon, haram, seoyeon));
    jdbc.update("update member set left_at = now() where id = ?", seoyeon);
    long gone = fixtures.member(trip, fixtures.user(KAKAO_SEOYEON + 1), "가은", null, Instant.now());

    list(KAKAO_HARAM)
        .andExpect(jsonPath("$.settlement.members.length()").value(4))
        .andExpect(jsonPath("$.settlement.members[?(@.memberId == %d)]", gone).isEmpty())
        .andExpect(jsonPath("$.settlement.members[3].memberId").value(seoyeon))
        .andExpect(jsonPath("$.settlement.members[3].balanceWon").value(20_000))
        .andExpect(jsonPath("$.settlement.transfers[0].fromMemberId").value(haram))
        .andExpect(jsonPath("$.settlement.transfers[0].toMemberId").value(seoyeon));
  }

  private void create(long kakaoUserId, String body) throws Exception {
    mvc.perform(
            post("/trips/{t}/expenses", trip)
                .cookie(Sessions.login(mvc, kakaoUserId))
                .with(csrf())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isCreated());
  }

  private ResultActions list(long kakaoUserId) throws Exception {
    return mvc.perform(get("/trips/{t}/expenses", trip).cookie(Sessions.login(mvc, kakaoUserId)));
  }
}
