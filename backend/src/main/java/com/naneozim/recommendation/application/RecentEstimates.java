package com.naneozim.recommendation.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 자동 분석의 최근 결과(S24). 이름에 사람 이름이 섞여도 남에게 쓰이거나 DB에 남지 않게, 계정마다 나눠 서버 메모리에 1시간만 둔다(log 12/23 자동 분석의 최근
 * 결과). 여러 사람이 함께 쓰는 catalog_suggestion과 섞지 않는다. 모델과 지시문은 다시 띄워야 바뀌고 그때 비워지므로 키에 넣지 않는다.
 */
@Component
class RecentEstimates {

  static final Duration TTL = Duration.ofHours(1);
  static final int MAX_ENTRIES = 5_000;

  /** nameKey는 민감정보를 지우고 정규화한 이름, catalogVersion은 보낸 품목 목록의 지문. */
  record Key(long userId, String nameKey, int catalogVersion) {}

  private record Entry(ItemEstimate estimate, Instant expiresAt) {}

  private final Clock clock;
  // 넣은 순서가 곧 만료 순서라 앞에서부터 버린다
  private final Map<Key, Entry> entries = new LinkedHashMap<>();

  @Autowired
  RecentEstimates() {
    this(Clock.systemUTC());
  }

  RecentEstimates(Clock clock) {
    this.clock = clock;
  }

  synchronized Optional<ItemEstimate> find(Key key) {
    dropExpired();
    return Optional.ofNullable(entries.get(key)).map(Entry::estimate);
  }

  synchronized void save(Key key, ItemEstimate estimate) {
    dropExpired();
    entries.remove(key);
    if (entries.size() >= MAX_ENTRIES) {
      entries.remove(entries.keySet().iterator().next());
    }
    entries.put(key, new Entry(estimate, clock.instant().plus(TTL)));
  }

  /** 탈퇴한 계정의 결과를 모두 지운다. */
  synchronized void forget(long userId) {
    entries.keySet().removeIf(key -> key.userId() == userId);
  }

  /** 찾고 저장할 때뿐 아니라 1분마다 지워, 요청이 없어도 1시간을 넘겨 남지 않게 한다. */
  @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.MINUTES)
  synchronized void dropExpired() {
    Instant now = clock.instant();
    var oldest = entries.values().iterator();
    while (oldest.hasNext() && !oldest.next().expiresAt().isAfter(now)) {
      oldest.remove();
    }
  }
}
