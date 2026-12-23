package com.naneozim.recommendation.application;

import com.naneozim.common.security.LoginAccounts;
import com.naneozim.member.application.AiPreferences;
import com.naneozim.recommendation.infra.*;
import com.naneozim.recommendation.infra.ResponsesOutcome.Failed;
import java.math.BigDecimal;
import java.time.*;
import java.util.function.Supplier;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@EnableConfigurationProperties(AiBudget.Prices.class)
record AiBudget(
    Prices prices,
    OpenAiProperties provider,
    TransactionTemplate tx,
    JdbcClient jdbc,
    LoginAccounts accounts,
    AiPreferences preferences,
    CallRateLimiter limiter)
    implements ModelCaller.Dispatch {
  @ConfigurationProperties("ai")
  record Prices(
      String pricedModel,
      BigDecimal inputUsd,
      BigDecimal outputUsd,
      BigDecimal krwPerUsd,
      int maxInputTokens,
      boolean textEnabled,
      boolean photoEnabled,
      boolean destinationEnabled,
      boolean directOnly) {
    boolean valid(String model) {
      return model != null
          && !model.isBlank()
          && model.equals(pricedModel)
          && maxInputTokens > 0
          && java.util.stream.Stream.of(inputUsd, outputUsd, krwPerUsd)
              .allMatch(rate -> rate != null && rate.signum() > 0);
    }

    // 이미지 토큰 포함. 단가는 백만 토큰당 USD, 원 미만도 버리지 않는다.
    BigDecimal won(int input, int output) {
      return inputUsd
          .multiply(BigDecimal.valueOf(input))
          .add(outputUsd.multiply(BigDecimal.valueOf(output)))
          .multiply(krwPerUsd)
          .movePointLeft(6);
    }
  }

  private static boolean isDestination(Attempt attempt) {
    return attempt == Attempt.FIRST || attempt == Attempt.RETRY;
  }

  private static boolean isPhoto(Attempt attempt) {
    return attempt == Attempt.CONFIRMED_PHOTO;
  }

  @Override
  public boolean isOpen(Attempt attempt) {
    boolean enabled =
        isDestination(attempt)
            ? prices.destinationEnabled()
            : isPhoto(attempt) ? prices.photoEnabled() : prices.textEnabled();
    boolean allowedProvider =
        !prices.directOnly() || "https://api.openai.com/v1".equals(provider.baseUrl());
    return enabled && allowedProvider && prices.valid(provider.model());
  }

  @Override
  public ResponsesOutcome send(
      long user, Attempt attempt, ResponsesRequest request, Supplier<ResponsesOutcome> call) {
    boolean destination = isDestination(attempt);
    boolean photo = isPhoto(attempt);
    if (!isOpen(attempt) || request.maxOutputTokens() <= 0) return new Failed(ModelFailure.OFF);
    BigDecimal max = prices.won(prices.maxInputTokens(), request.maxOutputTokens());
    Reservation r =
        tx.execute(
            status -> {
              var held = reserve(user, attempt, destination, photo, max);
              if (held.failure() == null && !limiter.tryAcquire(request.schemaName(), user)) {
                status.setRollbackOnly();
                return new Reservation(null, ModelFailure.RATE_LIMITED);
              }
              return held;
            });
    if (r.failure() != null) return new Failed(r.failure());
    ResponsesOutcome result = call.get();
    var usage = result.usage();
    // 타임아웃 등 과금 여부가 불분명하면 예약액 유지. 월이 넘어가도 예약한 달에 정산한다.
    if (usage.inputTokens() > 0 && usage.outputTokens() > 0) {
      BigDecimal delta = prices.won(usage.inputTokens(), usage.outputTokens()).subtract(max);
      jdbc.sql("update ai_month set won=won+? where month_start=?")
          .params(delta, r.month())
          .update();
    }
    return result;
  }

  private record Reservation(LocalDate month, ModelFailure failure) {}

  static LocalDate day(Instant now) {
    return now.atZone(ZoneId.of("Asia/Seoul")).toLocalDate();
  }

  private Reservation reserve(
      long user, Attempt attempt, boolean destination, boolean photo, BigDecimal max) {
    if (!destination) {
      accounts.lock(user);
      var choice = preferences.get(user);
      Boolean allowed = photo ? choice.photoAcknowledged() : choice.textEnabled();
      // 기존 수동 검색은 요청별 externalProcessing 확인을 마쳤다. 이전 버전 선택은 재사용하지 않는다.
      boolean manual =
          attempt == Attempt.NAME_MATCH
              && allowed == null
              && jdbc.sql("select 1 from ai_preference where user_id=? and channel='TEXT'")
                  .param(user)
                  .query(Integer.class)
                  .optional()
                  .isEmpty();
      if (!manual && !Boolean.TRUE.equals(allowed))
        return new Reservation(null, ModelFailure.DECLINED);
    }
    LocalDate today = day(Instant.now());
    LocalDate month = today.withDayOfMonth(1);
    jdbc.sql("insert into ai_month values(?,0) on conflict do nothing").param(month).update();
    BigDecimal total =
        jdbc.sql("select won from ai_month where month_start=? for update")
            .param(month)
            .query(BigDecimal.class)
            .single()
            .add(max);
    if (total.compareTo(BigDecimal.valueOf(30000)) > 0)
      return new Reservation(null, ModelFailure.BUDGET);
    if (!destination
        && jdbc.sql(
                    """
                   INSERT INTO ai_daily VALUES (?,?,?,1)
                   ON CONFLICT (user_id,day_kst,channel) DO UPDATE SET calls=ai_daily.calls+1
                   WHERE ai_daily.calls < ?
                   """)
                .params(user, today, photo ? "PHOTO" : "TEXT", photo ? 10 : 30)
                .update()
            == 0) return new Reservation(null, ModelFailure.DAILY_LIMIT);
    jdbc.sql("update ai_month set won=? where month_start=?").params(total, month).update();
    if (total.compareTo(BigDecimal.valueOf(24000)) >= 0
        && total.subtract(max).compareTo(BigDecimal.valueOf(24000)) < 0)
      LoggerFactory.getLogger(AiBudget.class).warn("AI monthly budget >= 80% month={}", month);
    return new Reservation(month, null);
  }
}
