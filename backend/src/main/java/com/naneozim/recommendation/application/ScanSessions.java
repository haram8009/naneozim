package com.naneozim.recommendation.application;

import com.naneozim.common.error.*;
import com.naneozim.recommendation.api.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class ScanSessions {
  private final JsonMapper json;

  ScanSessions(JsonMapper json) {
    this.json = json;
  }

  private record Key(long member, UUID request) {}

  private record Receipt(byte[] digest, ScanConfirmResponse response, Instant expires) {}

  private final Map<Key, Receipt> receipts = new ConcurrentHashMap<>();
  private final Object[] locks = java.util.stream.Stream.generate(Object::new).limit(64).toArray();

  // 분석 식별자와 같은 수명이다. 이름과 사진 대신 요청 요약과 처리 결과만 남긴다.
  ScanConfirmResponse once(
      long user,
      long trip,
      long member,
      ScanConfirmRequest input,
      Supplier<ScanConfirmResponse> apply) {
    Key key = new Key(member, input.requestId());
    synchronized (locks[Math.floorMod(key.hashCode(), locks.length)]) {
      Scope scope = analyses.get(input.analysisId());
      if (scope == null
          || scope.user != user
          || scope.trip != trip
          || scope.member != member
          || !scope.expires.isAfter(Instant.now()))
        throw ApiException.withMessage(ErrorCode.INVALID_INPUT, "사진을 다시 분석해 주세요.");
      byte[] digest;
      try {
        digest = MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(input));
      } catch (NoSuchAlgorithmException e) {
        throw new IllegalStateException(e);
      }
      Receipt previous = receipts.get(key);
      if (previous != null) {
        if (!Arrays.equals(previous.digest, digest)) throw ApiException.of(ErrorCode.INVALID_INPUT);
        return previous.response;
      }
      var ids = new HashSet<String>();
      if (input.rows().stream().anyMatch(row -> !ids.add(row.clientRowId())))
        throw ApiException.of(ErrorCode.INVALID_INPUT);
      // 쓰기 트랜잭션이 커밋된 뒤에만 재전송에 응답한다.
      ScanConfirmResponse result = apply.get();
      receipts.put(key, new Receipt(digest, result, scope.expires));
      return result;
    }
  }

  private record Scope(long user, long trip, long member, Instant expires) {}

  private final Map<UUID, Scope> analyses = new ConcurrentHashMap<>();

  public UUID open(long user, long trip, long member) {
    UUID id = UUID.randomUUID();
    analyses.put(id, new Scope(user, trip, member, Instant.now().plusSeconds(1800)));
    return id;
  }

  @Scheduled(fixedDelay = 600000)
  void expire() {
    var now = Instant.now();
    receipts.values().removeIf(r -> !r.expires.isAfter(now));
    analyses.values().removeIf(scope -> !scope.expires().isAfter(now));
  }
}
