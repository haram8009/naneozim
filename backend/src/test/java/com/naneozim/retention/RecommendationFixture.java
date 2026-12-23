package com.naneozim.retention;

import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;

/** 이전 앱으로 새 스키마를 검증할 때도 추천 이력의 삭제와 다른 멤버의 보존을 검사한다. */
final class RecommendationFixture {
  static boolean present(JdbcTemplate jdbc) {
    return jdbc.queryForObject(
        "select to_regclass('item_recommendation') is not null", Boolean.class);
  }

  static List<String> tables(JdbcTemplate jdbc, List<String> existing) {
    if (!present(jdbc)) return existing;
    var tables = new ArrayList<>(existing);
    tables.add("item_recommendation");
    return tables;
  }

  static void insert(JdbcTemplate jdbc, long member) {
    if (present(jdbc)) {
      jdbc.update(
          """
    insert into item_recommendation(member_id,user_id,identity_key,item_id,item_version,action)
    select id,user_id,'n:개인',42,0,'LATER' from member where id=?
    """,
          member);
    }
  }
}
