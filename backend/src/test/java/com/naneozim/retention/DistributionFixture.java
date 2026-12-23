package com.naneozim.retention;

import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;

/** 미리보기와 적용을 차례로 배포하는 동안 설치된 분배 표의 삭제를 검증한다. */
final class DistributionFixture {
  private static boolean present(JdbcTemplate jdbc, String table) {
    return jdbc.queryForObject("select to_regclass(?) is not null", Boolean.class, table);
  }

  static List<String> tables(JdbcTemplate jdbc, List<String> existing) {
    var tables = new ArrayList<>(existing);
    if (present(jdbc, "distribution_preview")) {
      tables.add("distribution_preview");
      tables.add("distribution_requests");
    }
    if (present(jdbc, "distribution_receipt")) tables.add("distribution_receipt");
    return tables;
  }

  static void insert(JdbcTemplate jdbc, long member) {
    if (present(jdbc, "distribution_preview")) {
      jdbc.update(
          """
          insert into distribution_preview(trip_id, member_id, user_id, session_hash, request_id, expires_at)
          select trip_id, id, user_id, 'session', gen_random_uuid(), now() + interval '15 minutes'
          from member where id = ?
          """,
          member);
      jdbc.update(
          """
          insert into distribution_requests(member_id, user_id, recent)
          select id, user_id, array[now()] from member where id = ?
          """,
          member);
    }
    if (present(jdbc, "distribution_receipt")) {
      jdbc.update(
          """
          insert into distribution_receipt(member_id, user_id, idempotency_key, preview_id, item_ids)
          select id, user_id, gen_random_uuid(), gen_random_uuid(), '[]' from member where id = ?
          """,
          member);
    }
  }
}
