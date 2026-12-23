package com.naneozim.recommendation.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.security.LoginAccounts;
import com.naneozim.member.application.AiPreferences;
import com.naneozim.recommendation.application.ItemEstimateAnswer.Row;
import com.naneozim.recommendation.application.ModelResult.Failure;
import com.naneozim.recommendation.application.ModelResult.Success;
import com.naneozim.recommendation.application.RecentEstimates.Key;
import com.naneozim.reference.application.Catalog;
import com.naneozim.reference.application.CatalogEntry;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 사전에 없는 이름들의 후보와 예상 무게(S24). 최근 결과 → 분석 중인 같은 이름 → 외부 AI 순서로 찾고, 남은 이름만 모아 한 번 보낸다. 실패해도 던지지 않고
 * 상태로 준다. 외부 호출과 기다리기는 트랜잭션 밖에서 한다.
 *
 * <p>같은 이름을 분석 중인지는 계정마다 따로 본다(동의와 횟수가 계정마다 다르다). 서버가 한 대라 메모리에서 본다.
 */
@Component
class ItemEstimates {

  static final String REUSED = "naneozim.ai.item.reused";

  /** 이보다 무거운 답은 틀린 것으로 본다. 수하물 허용량의 상한(api.md)과 같다. */
  static final int MAX_WEIGHT_G = 100_000;

  private final Catalog catalog;
  private final AiPreferences preferences;
  private final RecentEstimates recent;
  private final ModelCaller model;
  private final LoginAccounts accounts;
  private final TransactionTemplate tx;
  private final MeterRegistry meters;
  private final ConcurrentMap<Key, CompletableFuture<ItemEstimate>> running =
      new ConcurrentHashMap<>();

  ItemEstimates(
      Catalog catalog,
      AiPreferences preferences,
      RecentEstimates recent,
      ModelCaller model,
      LoginAccounts accounts,
      TransactionTemplate tx,
      MeterRegistry meters) {
    this.catalog = catalog;
    this.preferences = preferences;
    this.recent = recent;
    this.model = model;
    this.accounts = accounts;
    this.tx = tx;
    this.meters = meters;
  }

  /**
   * @param names 정규화한 이름 → 보낼 이름(민감정보를 지운 것)
   * @return 정규화한 이름 → 결과. 넘긴 이름이 모두 있다
   */
  Map<String, ItemEstimate> find(long userId, Map<String, String> names, Attempt attempt) {
    Map<String, ItemEstimate> found = new HashMap<>();
    if (names.isEmpty()) {
      return found;
    }
    long deadline = System.nanoTime() + attempt.timeout().toNanos();
    List<CatalogEntry> entries = catalog.entries();
    int version = CatalogPrompt.catalogVersion(entries);
    Map<Key, String> missing = new LinkedHashMap<>();
    names.forEach(
        (nameKey, name) -> {
          Key key = new Key(userId, nameKey, version);
          if (!reuse(key, found)) {
            missing.put(key, name);
          }
        });
    if (missing.isEmpty()) {
      return found;
    }
    // 꺼져 있으면 동의를 물어도 소용없으므로 먼저 본다
    if (!model.isEnabled(attempt)) {
      return fill(found, missing.keySet(), ItemAnalysisStatus.OFF);
    }
    if (!Boolean.TRUE.equals(preferences.get(userId).textEnabled())) {
      return fill(found, missing.keySet(), ItemAnalysisStatus.CONSENT_REQUIRED);
    }

    Map<Key, CompletableFuture<ItemEstimate>> mine = new LinkedHashMap<>();
    Map<Key, CompletableFuture<ItemEstimate>> others = new LinkedHashMap<>();
    try {
      for (Key key : missing.keySet()) {
        CompletableFuture<ItemEstimate> own = new CompletableFuture<>();
        CompletableFuture<ItemEstimate> other = running.putIfAbsent(key, own);
        if (other == null) {
          mine.put(key, own);
        } else {
          others.put(key, other);
        }
      }
      // 처음 본 뒤 자리를 잡기 전에 앞 요청이 끝났을 수 있다. 결과를 먼저 저장하고 자리를 비우므로 다시 보면 있다
      List<Key> ask = mine.keySet().stream().filter(key -> !reuse(key, found)).toList();
      if (!ask.isEmpty()) {
        found.putAll(ask(userId, ask, missing, entries, attempt));
      }
    } finally {
      // 예외로 끝나도 기다리는 요청을 놓아준다
      mine.forEach(
          (key, own) -> {
            running.remove(key, own);
            own.complete(
                found.getOrDefault(key.nameKey(), ItemEstimate.empty(ItemAnalysisStatus.FAILED)));
          });
    }
    others.forEach((key, other) -> found.put(key.nameKey(), await(other, deadline)));
    return found;
  }

  private boolean reuse(Key key, Map<String, ItemEstimate> found) {
    var saved = recent.find(key);
    saved.ifPresent(
        estimate -> {
          meters.counter(REUSED).increment();
          found.put(key.nameKey(), estimate);
        });
    return saved.isPresent();
  }

  private Map<String, ItemEstimate> ask(
      long userId,
      List<Key> keys,
      Map<Key, String> names,
      List<CatalogEntry> entries,
      Attempt attempt) {
    ModelResult<ItemEstimateAnswer> answer =
        model.call(
            userId,
            ItemEstimatePrompt.request(keys.stream().map(names::get).toList(), entries),
            ItemEstimateAnswer.class,
            attempt);
    if (answer instanceof Failure<ItemEstimateAnswer> failure) {
      ItemAnalysisStatus status =
          switch (failure.reason()) {
            case OFF, BUDGET -> ItemAnalysisStatus.OFF;
            case DECLINED -> ItemAnalysisStatus.CONSENT_REQUIRED;
            case DAILY_LIMIT -> ItemAnalysisStatus.LIMITED;
            default -> ItemAnalysisStatus.FAILED;
          };
      return fill(new HashMap<>(), keys, status);
    }
    List<Row> rows = ((Success<ItemEstimateAnswer>) answer).value().rows();
    Set<Long> known = entries.stream().map(CatalogEntry::id).collect(Collectors.toSet());
    Map<String, ItemEstimate> found = new HashMap<>();
    Map<Key, ItemEstimate> reusable = new LinkedHashMap<>();
    for (int i = 0; i < keys.size(); i++) {
      Key key = keys.get(i);
      ItemEstimate estimate = read(rows, i + 1, known);
      // 답이 실행마다 흔들려, 후보가 없던 답을 다시 쓰면 맞는 품목이 있는 이름도 계속 비어 보인다(#485)
      if (!estimate.ids().isEmpty()) {
        reusable.put(key, estimate);
      }
      found.put(key.nameKey(), estimate);
    }
    save(userId, reusable);
    return found;
  }

  /**
   * 답을 기다리는 사이 탈퇴했으면 저장하지 않는다. 계정을 잠근 채 저장하므로 탈퇴가 먼저면 계정이 없고, 저장이 먼저면 탈퇴가 커밋한 뒤 {@link #forget}이
   * 지운다.
   */
  private void save(long userId, Map<Key, ItemEstimate> estimates) {
    if (estimates.isEmpty()) {
      return;
    }
    try {
      tx.executeWithoutResult(
          status -> {
            accounts.lock(userId);
            estimates.forEach(recent::save);
          });
    } catch (ApiException e) {
      // 계정이 없다. 이 요청은 뒤의 멤버 확인에서 404가 된다
    }
  }

  /** 탈퇴를 커밋한 뒤 부른다. */
  void forget(long userId) {
    recent.forget(userId);
  }

  /** 그 번호의 답이 꼭 하나여야 쓴다. 목록 밖·중복 품목과 넷째부터, 말이 안 되는 무게는 버린다. */
  private static ItemEstimate read(List<Row> rows, int no, Set<Long> known) {
    List<Row> answers =
        rows == null
            ? List.of()
            : rows.stream().filter(Objects::nonNull).filter(row -> eq(row.no(), no)).toList();
    if (answers.size() != 1 || answers.getFirst().ids() == null) {
      return ItemEstimate.empty(ItemAnalysisStatus.FAILED);
    }
    Row answer = answers.getFirst();
    List<Long> ids =
        answer.ids().stream()
            .filter(Objects::nonNull)
            .filter(known::contains)
            .distinct()
            .limit(CatalogPrompt.MAX_CANDIDATES)
            .toList();
    Integer weight = answer.unitWeightG();
    boolean plausible = weight != null && weight > 0 && weight <= MAX_WEIGHT_G;
    return ItemEstimate.of(ids, plausible ? weight : null);
  }

  private static boolean eq(Integer value, int no) {
    return value != null && value == no;
  }

  /** 다른 요청의 결과를 내 시간 제한까지만 기다린다. */
  private static ItemEstimate await(CompletableFuture<ItemEstimate> other, long deadline) {
    try {
      return other.get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } catch (ExecutionException | TimeoutException e) {
      // 아래에서 FAILED로 준다
    }
    return ItemEstimate.empty(ItemAnalysisStatus.FAILED);
  }

  private static Map<String, ItemEstimate> fill(
      Map<String, ItemEstimate> found, Iterable<Key> keys, ItemAnalysisStatus status) {
    keys.forEach(key -> found.put(key.nameKey(), ItemEstimate.empty(status)));
    return found;
  }
}
