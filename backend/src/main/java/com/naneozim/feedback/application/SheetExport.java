package com.naneozim.feedback.application;

import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

public record SheetExport(JdbcTemplate jdbc, TransactionTemplate tx, Sheet sheet) {
  public record Entry(long id, String summary) {}

  public interface Sheet {
    // 완전히 빈 행만 empty다. 읽기 오류나 잘못된 값은 예외로 중단한다.
    Optional<Entry> read(long row);

    void writeRaw(long row, Entry entry);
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
    // 첫 줄은 제목이다. 시간 초과된 쓰기가 뒤늦게 완료돼도 같은 칸에 같은 값이 남는다.
    long row = Math.addExact(id, 1);
    Entry entry = new Entry(id, summaries.getFirst());
    var existing = sheet.read(row);
    if (existing.isEmpty()) {
      sheet.writeRaw(row, entry);
    } else if (!existing.get().equals(entry)) {
      throw new IllegalStateException("의견 시트의 ID 또는 요약이 다릅니다.");
    }
    jdbc.update("update feedback set sync_status = 'SENT' where id = ?", id);
    return true;
  }
}
