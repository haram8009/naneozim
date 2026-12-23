package com.naneozim.member.application;

import static org.assertj.core.api.Assertions.*;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.security.LoginAccounts;
import com.naneozim.support.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

// 한 항목만 켠 서버. 끄고 켜는 항목이 서로 바뀌지 않는지 본다(#528)
@IntegrationTest
class AiPreferencesChannelTest {
  @Autowired JdbcTemplate jdbc;
  @Autowired JdbcClient client;
  @Autowired LoginAccounts accounts;
  @Autowired TransactionTemplate tx;

  record On(boolean text, boolean photo) implements AiAvailability {}

  @Test
  void 꺼_둔_항목의_허용만_거절한다() {
    long user = new TripFixtures(jdbc).user(528_001_234L);
    jdbc.update("delete from ai_preference where user_id=?", user);
    var photoOnly = new AiPreferences(client, accounts, new On(false, true), event -> {});
    assertThatThrownBy(() -> save(photoOnly, user, "TEXT")).isInstanceOf(ApiException.class);
    save(photoOnly, user, "PHOTO");
    assertThat(photoOnly.get(user).photoAcknowledged()).isTrue();
    assertThat(photoOnly.get(user).textEnabled()).isNull();
    assertThat(photoOnly.get(user).available().photo()).isTrue();
    assertThat(photoOnly.get(user).available().text()).isFalse();
  }

  private void save(AiPreferences preferences, long user, String channel) {
    int version = channel.equals("TEXT") ? 2 : 1;
    tx.executeWithoutResult(status -> preferences.update(user, channel, true, version));
  }
}
