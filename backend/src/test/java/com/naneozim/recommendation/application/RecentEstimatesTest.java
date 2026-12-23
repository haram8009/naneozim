package com.naneozim.recommendation.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.recommendation.application.RecentEstimates.Key;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

// 자동 분석의 최근 결과(S24, log 12/23)
class RecentEstimatesTest {

  static final ItemEstimate ESTIMATE = ItemEstimate.of(List.of(1L), 180);

  static class TestClock extends Clock {
    Instant now = Instant.parse("2026-12-23T00:00:00Z");

    @Override
    public Instant instant() {
      return now;
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }
  }

  TestClock clock = new TestClock();
  RecentEstimates recent = new RecentEstimates(clock);

  @Test
  void 한_시간이_지나면_쓰지_않는다() {
    Key key = new Key(1, "배터리", 7);
    recent.save(key, ESTIMATE);

    clock.now = clock.now.plus(RecentEstimates.TTL).minusMillis(1);
    assertThat(recent.find(key)).contains(ESTIMATE);
    clock.now = clock.now.plus(Duration.ofMillis(1));
    assertThat(recent.find(key)).isEmpty();
  }

  @Test
  void 계정이나_사전이_다르면_쓰지_않는다() {
    recent.save(new Key(1, "배터리", 7), ESTIMATE);

    assertThat(recent.find(new Key(2, "배터리", 7))).isEmpty();
    assertThat(recent.find(new Key(1, "배터리", 8))).isEmpty();
  }

  @Test
  void 가득_차면_가장_오래된_것부터_버린다() {
    for (int i = 0; i <= RecentEstimates.MAX_ENTRIES; i++) {
      recent.save(new Key(i, "배터리", 7), ESTIMATE);
    }

    assertThat(recent.find(new Key(0, "배터리", 7))).isEmpty();
    assertThat(recent.find(new Key(1, "배터리", 7))).isPresent();
    assertThat(recent.find(new Key(RecentEstimates.MAX_ENTRIES, "배터리", 7))).isPresent();
  }
}
