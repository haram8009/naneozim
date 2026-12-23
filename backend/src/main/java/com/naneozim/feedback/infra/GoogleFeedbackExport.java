package com.naneozim.feedback.infra;

import com.naneozim.feedback.application.SheetExport;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

/** 한 번의 전송에 쓸 시트와 단기 토큰만 받는다. 외부 전송은 서버 시작 시 실행하지 않는다. */
@Component
public final class GoogleFeedbackExport {
  private final JdbcTemplate jdbc;
  private final TransactionTemplate tx;
  private final RestClient client = GoogleFeedbackSheet.http();

  GoogleFeedbackExport(JdbcTemplate jdbc, TransactionTemplate tx) {
    this.jdbc = jdbc;
    this.tx = tx;
  }

  public int exportApproved(String spreadsheetId, String accessToken) {
    var sheet = new GoogleFeedbackSheet(spreadsheetId, accessToken, client);
    return new SheetExport(jdbc, tx, sheet).exportApproved();
  }
}
