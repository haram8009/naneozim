package com.naneozim.common.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

// 오류 기록에 입력 원문·인증 코드·DB 행 값이 남지 않는다(#344 W3, privacy-beta 오류 기록). 합성 오류로 확인한다
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class ErrorLogPrivacyTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(3_440_000_000L);
  private static final LocalDate START = LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(30);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  @Test
  void 처리하지_못한_예외는_버전과_예외_종류와_위치만_남긴다(CapturedOutput output) throws Exception {
    String secret = "비밀목적지" + KAKAO_IDS.incrementAndGet() % 1000;
    Cookie session = Sessions.login(mvc, KAKAO_IDS.incrementAndGet());
    // 그 목적지로 방을 만들면 DB가 목적지를 담은 메시지로 실패한다
    jdbc.execute(
        """
        create function fail_secret_trip() returns trigger language plpgsql as $$
        begin raise exception 'row contains %', new.destination; end $$
        """);
    jdbc.execute(
        "create trigger fail_secret_trip before insert on trip for each row when (new.destination = '"
            + secret
            + "') execute function fail_secret_trip()");
    try {
      mvc.perform(
              post("/trips")
                  .cookie(session)
                  .with(csrf())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(
                      """
                      {"destination":"%s","route":"DOMESTIC","startDate":"%s",
                       "endDate":"%s","hostName":"하람"}
                      """
                          .formatted(secret, START, START.plusDays(1))))
          .andExpect(status().isInternalServerError())
          .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
          .andExpect(jsonPath("$.message").value("잠시 후 다시 시도해 주세요."));
    } finally {
      jdbc.execute("drop trigger fail_secret_trip on trip");
      jdbc.execute("drop function fail_secret_trip()");
    }

    assertThat(output.getAll())
        .doesNotContain(secret)
        .contains("처리하지 못한 예외", "version=dev")
        .contains("PSQLException")
        .contains("at com.naneozim.");
  }

  @Test
  void 카카오_로그인_실패는_인가_코드_없이_남긴다(CapturedOutput output) throws Exception {
    String code = "secret-code-" + UUID.randomUUID();
    MockHttpServletResponse login = mvc.perform(get("/auth/kakao/login")).andReturn().getResponse();
    mvc.perform(
            get("/auth/kakao/callback")
                .cookie(Sessions.lastCookie(login, "SESSION"))
                .param("code", code)
                .param("state", Sessions.state(login)))
        .andExpect(status().isFound());

    assertThat(output.getAll())
        .contains("카카오 로그인 실패")
        .contains("NumberFormatException")
        .doesNotContain(code);
  }
}
