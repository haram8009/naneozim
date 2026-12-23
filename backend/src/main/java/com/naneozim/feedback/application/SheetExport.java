package com.naneozim.feedback.application;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

public record SheetExport(JdbcTemplate jdbc, TransactionTemplate tx, Sheet sheet) {
  public interface Sheet {
    boolean contains(long id);

    void appendRaw(long id, String summary);
  }

  /** 이번에 SENT로 바꾼 건수. 외부 요청이 실패하면 다음 실행에서 ID 대조부터 다시 한다. */
  public int exportApproved() {
    int sent = 0;
    for (long id :
        jdbc.queryForList(
            "select id from feedback where sync_status = 'APPROVED' order by id", Long.class)) {
      if (Boolean.TRUE.equals(tx.execute(status -> exportOne(id)))) {
        sent++;
      }
    }
    return sent;
  }

  private boolean exportOne(long id) {
    // 작업자가 둘이어도 한 번에 한 건만 전송한다. 앞서 보낸 행은 건별로 커밋한다.
    if (!Boolean.TRUE.equals(
        jdbc.queryForObject("select pg_try_advisory_xact_lock(350, 1)", Boolean.class))) {
      return false;
    }

    // 목록을 읽은 뒤 삭제됐거나 이미 보낸 건은 건너뛴다. 전송 중에는 탈퇴가 기다린다.
    var summaries =
        jdbc.queryForList(
            "select approved_summary from feedback where id = ? and sync_status = 'APPROVED' for update",
            String.class,
            id);
    if (summaries.isEmpty()) {
      return false;
    }
    if (!sheet.contains(id)) {
      sheet.appendRaw(id, summaries.getFirst());
    }
    jdbc.update("update feedback set sync_status = 'SENT' where id = ?", id);
    return true;
  }
}
