package com.naneozim.recommendation.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.support.Concurrent;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;

// T05 계정당 분당 5회(ai-packing.md 6장)
class CallRateLimiterTest {

  MutableClock clock = new MutableClock(Instant.parse("2026-12-21T00:00:00Z"));
  CallRateLimiter limiter = new CallRateLimiter(clock);

  @Test
  void 같은_계정은_1분에_5번까지만_된다() {
    for (int i = 0; i < 5; i++) {
      assertThat(limiter.tryAcquire("destination_tags", 1)).isTrue();
    }
    assertThat(limiter.tryAcquire("destination_tags", 1)).isFalse();
  }

  @Test
  void 같은_계정이_10번_동시에_불러도_5번만_된다() throws Exception {
    List<Callable<Boolean>> requests =
        Collections.nCopies(
            10, (Callable<Boolean>) () -> limiter.tryAcquire("destination_tags", 1));

    List<Boolean> results = Concurrent.atOnce(requests);

    assertThat(results).filteredOn(ok -> ok).hasSize(5);
  }

  @Test
  void 용도가_다르면_같은_계정도_따로_센다() {
    for (int i = 0; i < 5; i++) {
      limiter.tryAcquire("destination_tags", 1);
    }
    assertThat(limiter.tryAcquire("destination_tags", 1)).isFalse();
    assertThat(limiter.tryAcquire("catalog_suggestions", 1)).isTrue();
  }

  @Test
  void 다른_계정은_따로_센다() {
    for (int i = 0; i < 5; i++) {
      limiter.tryAcquire("destination_tags", 1);
    }
    assertThat(limiter.tryAcquire("destination_tags", 2)).isTrue();
  }

  @Test
  void 가장_오래된_호출에서_1분이_지나면_다시_된다() {
    limiter.tryAcquire("destination_tags", 1);
    clock.advance(Duration.ofSeconds(30));
    for (int i = 0; i < 4; i++) {
      limiter.tryAcquire("destination_tags", 1);
    }
    clock.advance(Duration.ofSeconds(29));
    assertThat(limiter.tryAcquire("destination_tags", 1)).isFalse();

    clock.advance(Duration.ofSeconds(1));
    assertThat(limiter.tryAcquire("destination_tags", 1)).isTrue();
    assertThat(limiter.tryAcquire("destination_tags", 1)).isFalse();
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
