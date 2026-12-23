package com.naneozim.feedback.infra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.naneozim.feedback.application.DailySummary;
import com.naneozim.feedback.application.FeedbackService;
import com.naneozim.feedback.application.NewFeedback;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.TripFixtures;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.RequestMatcher;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class FeedbackPrivacyTest {
  private static final String SHEETS =
      "https://sheets.googleapis.com/v4/spreadsheets/synthetic/values:";
  private static final String WEBHOOK = "https://discord.com/api/webhooks/350/synthetic-hook";
  // 의견의 자유 입력란에 붙여 넣은 1픽셀 PNG와 합성 개인정보를 사용한다.
  private static final String PNG =
      "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=";
  private static final String[] PRIVATE = {
    PNG, "OCR-350", "private-item-350", "screen-350", "version-350", "private-token-350"
  };
  @Autowired FeedbackService feedback;
  @Autowired JdbcTemplate jdbc;
  @Autowired TransactionTemplate tx;
  long user;

  @AfterEach
  void clean() {
    jdbc.update("delete from app_user where id = ?", user);
    jdbc.update("delete from feedback_daily_report where day_kst = date '2032-06-15'");
  }

  @Test
  void 사진과_인식_원문과_개인_품목이_들어와도_승인한_요약과_건수만_전송한다(CapturedOutput output) {
    user = new TripFixtures(jdbc).user(350_000_004L);
    var input =
        new NewFeedback(
            "BUG",
            "data:image/png;base64,"
                + PNG
                + " 인식 원문 OCR-350 개인 품목 private-item-350 인증 private-token-350",
            "screen-350",
            "version-350");
    long approved = feedback.receive(user, UUID.randomUUID(), input).id();
    long pending = feedback.receive(user, UUID.randomUUID(), input).id();
    jdbc.update(
        "update feedback set created_at = timestamptz '2032-06-15 23:59:59+09' where user_id = ?",
        user);
    assertThat(
            jdbc.update(
                """
        update feedback set approved_summary = '목록 표시 지연', sync_status = 'APPROVED'
        where id = ? and sync_status = 'PENDING'
        """,
                approved))
        .isOne();
    jdbc.update("update feedback set p0_alert = 'PENDING' where id = ?", pending);

    var builder = RestClient.builder();
    var server = MockRestServiceServer.bindTo(builder).build();
    var http = builder.build();
    expectSheet(server, approved);
    expectDiscord(server, "긴급 P0 의견 1건");
    expectDiscord(server, "2032-06-15 의견 접수 2건");

    var sheets = new GoogleFeedbackExport(jdbc, tx, "synthetic", http);
    assertThat(sheets.exportApproved("synthetic", "synthetic-oauth")).isOne();
    var discord = new DailySummary(jdbc, tx, text -> FeedbackDiscord.send(http, WEBHOOK, text));
    discord.run(Instant.parse("2032-06-15T15:00:00Z"));
    server.verify();
    assertThat(output.getAll())
        .doesNotContain(PRIVATE)
        .doesNotContain("synthetic-oauth", "synthetic-hook");
  }

  private RequestMatcher privateHeadersAbsent() {
    return request -> assertThat(request.getHeaders().toString()).doesNotContain(PRIVATE);
  }

  private void expectSheet(MockRestServiceServer server, long id) {
    long row = id + 1;
    String range = "Feedback!A" + row + ":I" + row;
    server
        .expect(
            requestTo(
                SHEETS
                    + "batchGet?ranges=Feedback!A1:I1&ranges="
                    + range
                    + "&valueRenderOption=FORMULA"))
        .andExpect(method(HttpMethod.GET))
        .andExpect(privateHeadersAbsent())
        .andExpect(content().bytes(new byte[0]))
        .andRespond(
            withSuccess(
                """
            {"spreadsheetId":"synthetic","valueRanges":[
              {"range":"Feedback!A1:I1","values":[["의견 ID","대표 ID","분류","검토 요약","심각도 제안","상태","담당","버전","승인 이슈 링크"]]},
              {"range":"%s"}]}
            """
                    .formatted(range),
                MediaType.APPLICATION_JSON));
    server
        .expect(requestTo(SHEETS + "batchUpdate"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(privateHeadersAbsent())
        .andExpect(
            content()
                .json(
                    """
            {"valueInputOption":"RAW","data":[
              {"range":"Feedback!A%d","values":[["%d"]]},
              {"range":"Feedback!D%d","values":[["목록 표시 지연"]]}]}
            """
                        .formatted(row, id, row),
                    JsonCompareMode.STRICT))
        .andRespond(
            withSuccess(
                """
            {"spreadsheetId":"synthetic","totalUpdatedCells":2}
            """,
                MediaType.APPLICATION_JSON));
  }

  private void expectDiscord(MockRestServiceServer server, String message) {
    server
        .expect(requestTo(WEBHOOK + "?wait=true"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(privateHeadersAbsent())
        .andExpect(headerDoesNotExist("Authorization"))
        .andExpect(
            content()
                .json(
                    """
            {"content":"%s","allowed_mentions":{"parse":[]}}
            """
                        .formatted(message),
                    JsonCompareMode.STRICT))
        .andRespond(withSuccess());
  }
}
