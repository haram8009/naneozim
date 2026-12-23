package com.naneozim.member.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.common.security.LoginAccounts;
import com.naneozim.member.api.AiPreferencesResponse;
import com.naneozim.member.api.AiPreferencesResponse.Available;
import com.naneozim.member.api.AiPreferencesResponse.NoticeVersion;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AiPreferences {
  // 텍스트 2: 누르지 않아도 보내는 자동 분석을 알린다(#440). 안내가 보내는 범위를 바꾸면 그 항목만 올려 다시 묻는다.
  private static final NoticeVersion CURRENT = new NoticeVersion(2, 1);
  private final JdbcClient jdbc;
  private final LoginAccounts accounts;
  private final AiAvailability available;
  private final ApplicationEventPublisher events;

  AiPreferences(
      JdbcClient jdbc,
      LoginAccounts accounts,
      AiAvailability available,
      ApplicationEventPublisher events) {
    this.events = events;
    this.jdbc = jdbc;
    this.accounts = accounts;
    this.available = available;
  }

  @Transactional(
      readOnly = true,
      isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
  public AiPreferencesResponse get(long userId) {
    accounts.require(userId);
    return read(userId);
  }

  @Transactional
  public AiPreferencesResponse update(long userId, String channel, boolean enabled, int version) {
    accounts.lockForUpdate(userId);
    if (!("TEXT".equals(channel) && version == CURRENT.text()
        || "PHOTO".equals(channel) && version == CURRENT.photo())) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    // 꺼 둔 동안 받은 허용이 켠 뒤에 쓰이지 않게 한다. 거절은 언제든 받는다(#528)
    if (enabled && !("TEXT".equals(channel) ? available.text() : available.photo())) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    int changed =
        jdbc.sql(
                """
               INSERT INTO ai_preference(user_id,channel,enabled,notice_version) VALUES (?,?,?,?)
               ON CONFLICT (user_id,channel) DO UPDATE
               SET enabled=excluded.enabled, notice_version=excluded.notice_version, changed_at=clock_timestamp()
               WHERE ai_preference.notice_version <= excluded.notice_version
               """)
            .params(userId, channel, enabled, version)
            .update();
    if (changed == 0) throw ApiException.of(ErrorCode.INVALID_INPUT);
    if ("TEXT".equals(channel) && !enabled) {
      events.publishEvent(new TextSharingDeclined(userId));
    }
    return read(userId);
  }

  private AiPreferencesResponse read(long userId) {
    return jdbc.sql(
            """
               SELECT bool_or(enabled) FILTER (WHERE channel='TEXT' AND notice_version=?) AS text_enabled,
        bool_or(enabled) FILTER (WHERE channel='PHOTO' AND notice_version=?) AS photo_acknowledged
               FROM ai_preference WHERE user_id=?
               """)
        .params(CURRENT.text(), CURRENT.photo(), userId)
        .query(
            (rs, n) ->
                new AiPreferencesResponse(
                    rs.getObject("text_enabled", Boolean.class),
                    rs.getObject("photo_acknowledged", Boolean.class),
                    CURRENT,
                    new Available(available.text(), available.photo())))
        .single();
  }
}
