package com.naneozim.feedback.infra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.TripFixtures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

@IntegrationTest
class GoogleFeedbackSheetTest {
  static final String BASE = "https://sheets.googleapis.com/v4/spreadsheets/test-id/values:";
  static final String HEADER =
      """
      ["의견 ID","대표 ID","분류","검토 요약","심각도 제안","상태","담당","버전","승인 이슈 링크"]
      """;
  @Autowired JdbcTemplate jdbc;
  @Autowired TransactionTemplate tx;
  MockRestServiceServer server;
  GoogleFeedbackExport job;
  long user;
  long id;
  long row;

  @BeforeEach
  void setUp() {
    var builder = RestClient.builder();
    server = MockRestServiceServer.bindTo(builder).build();
    job = new GoogleFeedbackExport(jdbc, tx, "test-id", builder.build());
    user = new TripFixtures(jdbc).user(350_000_002L);
    id =
        jdbc.queryForObject(
            """
        insert into feedback(user_id,category,text,screen,version,idempotency_key,sync_status,approved_summary)
        values (?, 'BUG','사진 인식 원문과 개인 품목명','secret','private',gen_random_uuid(),'APPROVED','목록 표시 지연')
        returning id
        """,
            Long.class,
            user);
    row = id + 1;
  }

  @AfterEach
  void cleanUp() {
    jdbc.update("delete from app_user where id = ?", user);
    server.verify();
  }

  String status() {
    return jdbc.queryForObject("select sync_status from feedback where id = ?", String.class, id);
  }

  void read(String header, String cells) {
    server
        .expect(
            requestTo(
                BASE
                    + "batchGet?ranges=Feedback!A1:I1&ranges=Feedback!A"
                    + row
                    + ":I"
                    + row
                    + "&valueRenderOption=FORMULA"))
        .andExpect(method(HttpMethod.GET))
        .andExpect(header("Authorization", "Bearer test-token"))
        .andRespond(
            withSuccess(
                """
            {"spreadsheetId":"test-id","valueRanges":[
              {"range":"Feedback!A1:I1","values":[%s]},
              {"range":"Feedback!A%d:I%d"%s}]}
            """
                    .formatted(header, row, row, cells),
                MediaType.APPLICATION_JSON));
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "test-id"})
  void 허용한_시트가_없거나_다르면_의견을_조회하기_전에_거절한다(String allowed) {
    var db = org.mockito.Mockito.mock(JdbcTemplate.class);
    var disabled = new GoogleFeedbackExport(db, tx, allowed);
    assertThatThrownBy(() -> disabled.exportApproved("production-id", "test-token"))
        .isInstanceOf(IllegalArgumentException.class);
    org.mockito.Mockito.verifyNoInteractions(db);
  }

  @Test
  void 전송_작업은_시트_ID가_주소이면_호출하지_않는다() {
    assertThatThrownBy(() -> job.exportApproved("https://invalid.example", "test-token"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(status()).isEqualTo("APPROVED");
  }

  @Test
  void 빈_행의_A와_D에만_ID와_요약을_RAW로_쓴다() {
    read(HEADER, "");
    server
        .expect(requestTo(BASE + "batchUpdate"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer test-token"))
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
            {"spreadsheetId":"test-id","totalUpdatedCells":2}
            """,
                MediaType.APPLICATION_JSON));
    assertThat(job.exportApproved("test-id", "test-token")).isOne();
    assertThat(status()).isEqualTo("SENT");
  }

  @Test
  void 같은_ID와_요약이_이미_있으면_운영자_열을_유지하고_다시_쓰지_않는다() {
    read(HEADER, ",\"values\":[[\"" + id + "\",\"\",\"BUG\",\"목록 표시 지연\",\"P0\"]]");
    assertThat(job.exportApproved("test-id", "test-token")).isOne();
    assertThat(status()).isEqualTo("SENT");
  }

  @Test
  void 제목이_다르면_쓰지_않는다() {
    read("[\"의견 ID\",\"검토 요약\"]", "");
    rejected();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "[\"\",\"대표\"]",
        "[\"F21\",\"\",\"BUG\",\"합성\"]",
        "[\"1\"]",
        "[\"\",\"\",\"\",\"기존\"]",
        "[\"=1\",\"\",\"\",\"기존\"]"
      })
  void 불완전하거나_잘못된_행을_덮어쓰지_않는다(String cells) {
    read(HEADER, ",\"values\":[" + cells + "]");
    rejected();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{}",
        "{\"spreadsheetId\":\"test-id\",\"totalUpdatedCells\":1}",
        "{\"spreadsheetId\":\"other\",\"totalUpdatedCells\":2}"
      })
  void 두_셀의_저장이_확인되지_않으면_승인_상태를_유지한다(String result) {
    read(HEADER, "");
    server
        .expect(requestTo(BASE + "batchUpdate"))
        .andRespond(withSuccess(result, MediaType.APPLICATION_JSON));
    rejected();
  }

  @Test
  void 외부_장애가_나도_오류_본문은_노출하지_않고_다음에_재시도한다() {
    read(HEADER, "");
    server
        .expect(requestTo(BASE + "batchUpdate"))
        .andRespond(withServerError().body("secret test-token 목록 표시 지연"));
    rejected();
  }

  void rejected() {
    assertThatThrownBy(() -> job.exportApproved("test-id", "test-token"))
        .isInstanceOf(IllegalStateException.class)
        .hasNoCause()
        .hasMessageNotContaining("secret")
        .hasMessageNotContaining("test-token")
        .hasMessageNotContaining("목록 표시 지연");
    assertThat(status()).isEqualTo("APPROVED");
  }
}
