package com.naneozim.recommendation.application;

import com.naneozim.common.security.LoginAccounts;
import com.naneozim.member.application.AiPreferences;
import com.naneozim.recommendation.infra.*;
import com.naneozim.recommendation.infra.ResponsesOutcome.Failed;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.function.Supplier;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@Service
@EnableConfigurationProperties(AiBudget.Prices.class)
record AiBudget(
    Prices prices,
    AiSwitch switches,
    TransactionTemplate tx,
    JdbcClient jdbc,
    LoginAccounts accounts,
    AiPreferences preferences,
    CallRateLimiter limiter,
    JsonMapper json)
    implements ModelCaller.Dispatch {
  private static final int OVERHEAD_TOKENS = 1000;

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
    return switches.callable(enabled);
  }

  /**
   * 예약할 입력 토큰의 상한. 토큰 하나는 1바이트 이상이므로 글자만 보내는 호출은 보낸 글의 UTF-8 바이트 수를 넘지 않는다(#693). 스키마는 공급자가 다른 모양으로
   * 바꿔 넣을 수 있어 두 배로 잡고, 메시지 구분 토큰의 여유를 더한다. 이미지 토큰은 미리 알 수 없어 사진은 모델의 최대 입력을 쓴다.
   */
  int inputLimit(Attempt attempt, ResponsesRequest request) {
    if (isPhoto(attempt)) return prices.maxInputTokens();
    long bytes =
        bytes(request.instructions())
            + bytes(request.input())
            + bytes(request.schemaName())
            + 2 * bytes(json.writeValueAsString(request.schema()))
            + OVERHEAD_TOKENS;
    return (int) Math.min(bytes, prices.maxInputTokens());
  }

  private static long bytes(String text) {
    return text.getBytes(StandardCharsets.UTF_8).length;
  }

  @Override
  public ResponsesOutcome send(
      long user, Attempt attempt, ResponsesRequest request, Supplier<ResponsesOutcome> call) {
    boolean destination = isDestination(attempt);
    boolean photo = isPhoto(attempt);
    if (!isOpen(attempt) || request.maxOutputTokens() <= 0) return new Failed(ModelFailure.OFF);
    BigDecimal max = prices.won(inputLimit(attempt, request), request.maxOutputTokens());
    Reservation r =
        tx.execute(
            status -> {
              var held = reserve(user, destination, photo, max);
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

  private Reservation reserve(long user, boolean destination, boolean photo, BigDecimal max) {
    if (!destination) {
      accounts.lock(user);
      var choice = preferences.get(user);
      Boolean allowed = photo ? choice.photoAcknowledged() : choice.textEnabled();
      if (!Boolean.TRUE.equals(allowed)) return new Reservation(null, ModelFailure.DECLINED);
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
