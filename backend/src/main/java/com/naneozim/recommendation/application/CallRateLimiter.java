package com.naneozim.recommendation.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 계정당 1분에 모델을 5번까지만 부르게 한다(ai-packing.md 6장). 서버 한 대의 메모리에서 센다. 지난 1분 안의 호출 시각을 용도·계정마다 들고 있다가 가장
 * 오래된 것이 1분을 넘으면 버린다. 용도(스키마 이름)마다 따로 세어, 처음 짐 고르기와 이름 매칭이 서로의 횟수를 쓰지 않는다(log 12/21 이름 매칭 API).
 */
@Component
class CallRateLimiter {

  static final int LIMIT = 5;
  static final Duration WINDOW = Duration.ofMinutes(1);

  private final Clock clock;
  private final ConcurrentMap<Key, Deque<Instant>> calls = new ConcurrentHashMap<>();

  @Autowired
  CallRateLimiter() {
    this(Clock.systemUTC());
  }

  CallRateLimiter(Clock clock) {
    this.clock = clock;
  }

  private record Key(String purpose, long userId) {}

  /** 지금 부를 수 있으면 한 번으로 세고 true. */
  boolean tryAcquire(String purpose, long userId) {
    Instant now = clock.instant();
    boolean[] acquired = {false};
    calls.compute(
        new Key(purpose, userId),
        (key, times) -> {
          Deque<Instant> recent = times == null ? new ArrayDeque<>() : times;
          while (!recent.isEmpty() && !recent.peekFirst().isAfter(now.minus(WINDOW))) {
            recent.pollFirst();
          }
          if (recent.size() < LIMIT) {
            recent.addLast(now);
            acquired[0] = true;
          }
          return recent;
        });
    return acquired[0];
  }

  /** 센 호출을 모두 잊는다. 통합 테스트가 테스트마다 부른다. */
  void clear() {
    calls.clear();
  }
}
