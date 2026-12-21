package com.naneozim.recommendation.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

// T05 계정당 분당 5회(ai-packing.md 6장)
class CallRateLimiterTest {

  MutableClock clock = new MutableClock(Instant.parse("2026-12-21T00:00:00Z"));
  CallRateLimiter limiter = new CallRateLimiter(clock);

  @Test
  void 같은_계정은_1분에_5번까지만_된다() {
    for (int i = 0; i < 5; i++) {
      assertThat(limiter.tryAcquire(1)).isTrue();
    }
    assertThat(limiter.tryAcquire(1)).isFalse();
  }

  @Test
  void 다른_계정은_따로_센다() {
    for (int i = 0; i < 5; i++) {
      limiter.tryAcquire(1);
    }
    assertThat(limiter.tryAcquire(2)).isTrue();
  }

  @Test
  void 가장_오래된_호출에서_1분이_지나면_다시_된다() {
    limiter.tryAcquire(1);
    clock.advance(Duration.ofSeconds(30));
    for (int i = 0; i < 4; i++) {
      limiter.tryAcquire(1);
    }
    clock.advance(Duration.ofSeconds(29));
    assertThat(limiter.tryAcquire(1)).isFalse();

    clock.advance(Duration.ofSeconds(1));
    assertThat(limiter.tryAcquire(1)).isTrue();
    assertThat(limiter.tryAcquire(1)).isFalse();
  }

  static class MutableClock extends Clock {
    private Instant now;

    MutableClock(Instant now) {
      this.now = now;
    }

    void advance(Duration d) {
      now = now.plus(d);
    }

    @Override
    public Instant instant() {
      return now;
    }

    @Override
    public ZoneOffset getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(java.time.ZoneId zone) {
      return this;
    }
  }
}
