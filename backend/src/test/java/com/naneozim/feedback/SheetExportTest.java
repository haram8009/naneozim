package com.naneozim.feedback;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.naneozim.feedback.application.SheetExport;
import com.naneozim.feedback.application.SheetExport.Entry;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.TripFixtures;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
class SheetExportTest {
  @Autowired JdbcTemplate jdbc;
  @Autowired TransactionTemplate tx;
  long user;
  long id;
  static final String SUMMARY = "목록에서 화면 전환이 느림";

  @BeforeEach
  void create() {
    user = new TripFixtures(jdbc).user(350_000_001L);
    id = submit();
  }

  @AfterEach
  void delete() {
    jdbc.update("delete from app_user where id = ?", user);
  }

  long submit() {
    return jdbc.queryForObject(
        """
        insert into feedback(user_id, category, text, screen, version, idempotency_key)
        values (?, 'BUG', '사진 인식 원문과 개인 품목명', 'token', 'secret', gen_random_uuid())
        returning id
        """,
        Long.class,
        user);
  }

  void approve(String summary) {
    jdbc.update(
        "update feedback set approved_summary = ?, sync_status = 'APPROVED' where id = ?",
        summary,
        id);
  }

  String status() {
    return jdbc.queryForObject("select sync_status from feedback where id = ?", String.class, id);
  }

  static class FakeSheet implements SheetExport.Sheet {
    final Map<Long, Entry> rows = new HashMap<>();

    @Override
    public Optional<Entry> read(long row) {
      return Optional.ofNullable(rows.get(row));
    }

    @Override
    public void writeRaw(long row, Entry entry) {
      rows.put(row, entry);
    }
  }

  @Test
  void 승인한_요약과_불변_ID만_한번_보낸다() {
    submit();
    FakeSheet sheet = new FakeSheet();
    SheetExport export = new SheetExport(jdbc, tx, sheet);
    assertThat(export.exportApproved()).isZero();
    approve(SUMMARY);
    assertThat(export.exportApproved()).isOne();
    assertThat(export.exportApproved()).isZero();
    assertThat(sheet.rows).isEqualTo(Map.of(id + 1, new Entry(id, SUMMARY)));
    assertThat(status()).isEqualTo("SENT");
  }

  @Test
  void 대상_행에_다른_의견이_있으면_덮어쓰지_않는다() {
    approve(SUMMARY);
    FakeSheet sheet = new FakeSheet();
    Entry other = new Entry(id + 1, "다른 의견");
    sheet.rows.put(id + 1, other);
    SheetExport export = new SheetExport(jdbc, tx, sheet);
    assertThatThrownBy(export::exportApproved).isInstanceOf(IllegalStateException.class);
    assertThat(sheet.rows.get(id + 1)).isEqualTo(other);
    assertThat(status()).isEqualTo("APPROVED");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "  ",
        " =IMPORTDATA()",
        "\t+1",
        "\n-1",
        "@SUM()",
        "사진 인식 원문과 개인 품목명",
        "사진 인식 원문과 개인 품목명\n",
        "\t사진 인식 원문과 개인 품목명"
      })
  void 빈_요약이나_수식이나_원문은_승인할_수_없다(String unsafe) {
    assertThatThrownBy(() -> approve(unsafe)).isInstanceOf(DataIntegrityViolationException.class);
    assertThat(status()).isEqualTo("PENDING");
  }

  @Test
  void 시간_초과된_첫_쓰기가_재시도_뒤에_도착해도_한_행만_남는다() {
    approve(SUMMARY);
    var sheet =
        new FakeSheet() {
          Runnable delayed;

          @Override
          public void writeRaw(long row, Entry entry) {
            if (delayed == null) {
              delayed = () -> super.writeRaw(row, entry);
              throw new IllegalStateException();
            }
            super.writeRaw(row, entry);
          }
        };
    SheetExport export = new SheetExport(jdbc, tx, sheet);
    assertThatThrownBy(export::exportApproved).isInstanceOf(IllegalStateException.class);
    assertThat(export.exportApproved()).isOne();
    sheet.delayed.run();
    assertThat(sheet.rows).isEqualTo(Map.of(id + 1, new Entry(id, SUMMARY)));
  }

  @Test
  void 시트_저장_직후_끊겨도_재시도하면_한_행만_남는다() {
    approve(SUMMARY);
    FakeSheet sheet =
        new FakeSheet() {
          @Override
          public void writeRaw(long row, Entry entry) {
            super.writeRaw(row, entry);
            throw new IllegalStateException();
          }
        };
    SheetExport export = new SheetExport(jdbc, tx, sheet);
    assertThatThrownBy(export::exportApproved).isInstanceOf(IllegalStateException.class);
    assertThat(status()).isEqualTo("APPROVED");
    assertThat(export.exportApproved()).isOne();
    assertThat(sheet.rows).isEqualTo(Map.of(id + 1, new Entry(id, SUMMARY)));
    assertThat(status()).isEqualTo("SENT");
  }

  @Test
  void 전송_실패_후_탈퇴하면_재시도해도_다시_생기지_않는다() {
    approve(SUMMARY);
    FakeSheet sheet =
        new FakeSheet() {
          @Override
          public Optional<Entry> read(long row) {
            throw new IllegalStateException();
          }
        };
    SheetExport export = new SheetExport(jdbc, tx, sheet);
    assertThatThrownBy(export::exportApproved).isInstanceOf(IllegalStateException.class);
    delete();
    assertThat(export.exportApproved()).isZero();
    assertThat(sheet.rows).isEmpty();
  }

  @Test
  void 겹쳐_실행해도_한_작업자만_시트를_연다() throws Exception {
    approve(SUMMARY);
    var entered = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    FakeSheet sheet =
        new FakeSheet() {
          @Override
          public Optional<Entry> read(long row) {
            entered.countDown();
            try {
              assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
            } catch (InterruptedException ex) {
              throw new AssertionError(ex);
            }
            return Optional.empty();
          }
        };
    SheetExport export = new SheetExport(jdbc, tx, sheet);
    try (var pool = Executors.newSingleThreadExecutor()) {
      var first = pool.submit(export::exportApproved);
      try {
        assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(export.exportApproved()).isZero();
      } finally {
        release.countDown();
      }
      assertThat(first.get(5, TimeUnit.SECONDS)).isOne();
      assertThat(sheet.rows).isEqualTo(Map.of(id + 1, new Entry(id, SUMMARY)));
    }
  }
}
