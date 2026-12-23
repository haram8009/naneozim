package com.naneozim.trip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import com.naneozim.trip.domain.BetaCohort;
import com.naneozim.trip.domain.Route;
import com.naneozim.trip.domain.Trip;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

// D-day(S1 인수 조건 8). 오늘은 부르는 쪽이 Asia/Seoul로 넘긴다. DB 없이 돈다
class TripDDayTest {

  private final Trip trip =
      new Trip(
          "졸업 여행",
          "오사카",
          Route.INTERNATIONAL,
          LocalDate.of(2026, 12, 20),
          LocalDate.of(2026, 12, 23),
          BetaCohort.REAL,
          null);

  @Test
  void 출발일까지_남은_날을_센다() {
    assertThat(trip.dDay(LocalDate.of(2026, 12, 11))).isEqualTo(9);
    assertThat(trip.dDay(LocalDate.of(2026, 12, 19))).isEqualTo(1);
  }

  @Test
  void 출발_당일은_0_지나면_음수다() {
    assertThat(trip.dDay(LocalDate.of(2026, 12, 20))).isZero();
    assertThat(trip.dDay(LocalDate.of(2026, 12, 22))).isEqualTo(-2);
  }

  @Test
  void 새_방은_분류_없이_만들_수_없다() {
    // 미분류(null)는 V16 전에 만든 방에만 있다. 새 방이 빠지면 집계에서 말없이 사라진다
    assertThatNullPointerException()
        .isThrownBy(
            () ->
                new Trip(
                    "졸업 여행",
                    "오사카",
                    Route.INTERNATIONAL,
                    LocalDate.of(2026, 12, 20),
                    LocalDate.of(2026, 12, 23),
                    null,
                    null));
  }
}
