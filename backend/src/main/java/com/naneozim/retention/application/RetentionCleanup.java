package com.naneozim.retention.application;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * 보관 기간이 지난 기록을 매일 지운다(#394, privacy-beta.md 보관 기준). 방마다 트랜잭션을 나눠, 한 방을 지우지 못해도 나머지는 지운다. 로그에는 방·계정
 * 번호 없이 건수만 남긴다.
 */
@Service
public class RetentionCleanup {

  private static final Logger log = LoggerFactory.getLogger(RetentionCleanup.class);
  private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
  private static final int CLOSED_TRIP_DAYS = 30;
  private static final int IDLE_TRIP_YEARS = 1;
  // 한 방의 모의 테스트는 그 방을 마지막으로 쓴 날 끝난 것으로 본다
  private static final int IDLE_DEMO_TRIP_DAYS = 14;
  private static final int GENERATED_DAYS = 90;

  private final ExpiredTrips trips;
  private final ExpiredRecords records;

  RetentionCleanup(ExpiredTrips trips, ExpiredRecords records) {
    this.trips = trips;
    this.records = records;
  }

  /** 멈춰야 하면 RETENTION_CRON을 "-"로 둔다. */
  @Scheduled(cron = "${naneozim.retention.cron}", zone = "Asia/Seoul")
  public void run() {
    ZonedDateTime now = ZonedDateTime.now(SEOUL);
    var cutoff =
        new ExpiredTrips.Cutoff(
            now.minusDays(CLOSED_TRIP_DAYS).toOffsetDateTime(),
            now.minusYears(IDLE_TRIP_YEARS).toOffsetDateTime(),
            now.minusDays(IDLE_DEMO_TRIP_DAYS).toOffsetDateTime());
    int deletedTrips = 0;
    int busyTrips = 0;
    for (long tripId : attempt("find", () -> trips.find(cutoff), List.<Long>of())) {
      try {
        if (trips.deleteIfExpired(tripId, cutoff)) {
          deletedTrips++;
        }
      } catch (PessimisticLockingFailureException e) {
        // 누가 쓰는 중인 방이다. 다음 날 다시 본다
        busyTrips++;
      } catch (RuntimeException e) {
        logFailure("trip", e);
      }
    }
    // 방을 지운 뒤에 봐야 이번에 지운 방의 것도 함께 지운다
    attempt("create-requests", records::deleteOrphanCreateRequests, 0);
    attempt("distribution-previews", records::deleteExpiredPreviews, 0);
    // 방을 지운 뒤에 봐야 이번에 마지막 방이 없어진 계정도 함께 지운다
    int deletedUsers = attempt("users", () -> records.deleteUnusedUsers(now.toOffsetDateTime()), 0);
    int deletedGenerated =
        attempt(
            "generated",
            () -> records.deleteGenerated(now.minusDays(GENERATED_DAYS).toOffsetDateTime()),
            0);
    log.info(
        "보관 기간 정리: trips={} busyTrips={} users={} generated={}",
        deletedTrips,
        busyTrips,
        deletedUsers,
        deletedGenerated);
  }

  /** 한 단계가 실패해도 나머지를 이어 간다. */
  private static <T> T attempt(String step, Supplier<T> action, T fallback) {
    try {
      return action.get();
    } catch (RuntimeException e) {
      logFailure(step, e);
      return fallback;
    }
  }

  /** DB 오류 문구에는 이름이나 번호가 들어갈 수 있어 종류만 남긴다. */
  private static void logFailure(String step, RuntimeException e) {
    log.error("보관 기간 정리 실패: step={} type={}", step, e.getClass().getSimpleName());
  }
}
