package com.naneozim.retention.application;

import java.time.OffsetDateTime;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 여행방에 딸리지 않은 기록 중 더 보관하지 않을 것을 지운다. */
@Component
class ExpiredRecords {

  private final JdbcClient jdbc;

  ExpiredRecords(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Transactional
  public int deleteExpiredPreviews() {
    jdbc.sql("delete from distribution_receipt where expires_at <= now()").update();
    return jdbc.sql("delete from distribution_preview where expires_at <= now()").update();
  }

  /**
   * 남은 멤버 기록도 살아 있는 세션도 없는 계정. 로그인한 채 아직 방을 만들지 않은 사람은 세션이 있어 남는다. 만든 지 하루가 안 된 계정은 로그인 중일 수 있어(계정을
   * 먼저, 세션을 나중에 저장한다) 두고 다음에 본다. 세션의 principal_name은 LoginUser의 문자열이다.
   */
  @Transactional
  public int deleteUnusedUsers(OffsetDateTime now) {
    return jdbc.sql(
            """
            delete from app_user u
            where u.created_at < :createdBefore
              and not exists (select 1 from member m where m.user_id = u.id)
              and not exists (
                select 1 from spring_session s
                where s.principal_name = 'LoginUser[userId=' || u.id || ']'
                  and s.expiry_time > :nowMillis)
            """)
        .param("createdBefore", now.minusDays(1))
        .param("nowMillis", now.toInstant().toEpochMilli())
        .update();
  }

  /** 방과 함께 멤버가 지워진 짐 추가의 재전송 기록. 멤버를 가리키는 FK가 없어 따로 지운다(V27). */
  @Transactional
  public int deleteOrphanCreateRequests() {
    return jdbc.sql(
            """
            delete from item_create_request r
            where not exists (select 1 from member m where m.id = r.member_id)
            """)
        .update();
  }

  /** AI가 만든 여행지 태그와 이름 매칭 결과. 미리 만든 태그(SEEDED)와 사람이 검토한 것은 남긴다. */
  @Transactional
  public int deleteGenerated(OffsetDateTime createdBefore) {
    int profiles =
        jdbc.sql(
                """
                delete from destination_profile
                where source = 'GENERATED' and reviewed_at is null and created_at < :createdBefore
                """)
            .param("createdBefore", createdBefore)
            .update();
    int suggestions =
        jdbc.sql("delete from catalog_suggestion where created_at < :createdBefore")
            .param("createdBefore", createdBefore)
            .update();
    return profiles + suggestions;
  }
}
