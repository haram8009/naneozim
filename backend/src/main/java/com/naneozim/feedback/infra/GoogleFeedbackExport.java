package com.naneozim.feedback.infra;

import com.naneozim.feedback.application.SheetExport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

/** 한 번의 전송에 쓸 시트와 단기 토큰만 받는다. 외부 전송은 서버 시작 시 실행하지 않는다. */
@Component
public final class GoogleFeedbackExport {
  private final JdbcTemplate jdbc;
  private final TransactionTemplate tx;
  private final RestClient client;
  private final String allowedId;

  @Autowired
  GoogleFeedbackExport(
      JdbcTemplate jdbc, TransactionTemplate tx, @Value("${SHEETS_ID:}") String allowedId) {
    this(jdbc, tx, allowedId, GoogleFeedbackSheet.http());
  }

  GoogleFeedbackExport(
      JdbcTemplate jdbc, TransactionTemplate tx, String allowedId, RestClient client) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.client = client;
    this.allowedId = allowedId;
  }

  public int exportApproved(String spreadsheetId, String accessToken) {
    if (allowedId.isBlank() || !allowedId.equals(spreadsheetId)) {
      throw new IllegalArgumentException("허용한 의견 시트가 아닙니다.");
    }
    var sheet = new GoogleFeedbackSheet(spreadsheetId, accessToken, client);
    return new SheetExport(jdbc, tx, sheet).exportApproved();
  }
}
