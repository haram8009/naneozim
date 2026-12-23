package com.naneozim.view.application;

import com.naneozim.trip.domain.Trip;
import com.naneozim.view.api.TripHomeResponse.TripSummary;
import java.time.LocalDate;
import java.time.ZoneId;

/** 홈과 내 여행이 함께 쓰는 여행 요약. */
final class TripSummaries {

  /** D-day의 오늘은 Asia/Seoul 기준이다(data-model trip). */
  private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

  private TripSummaries() {}

  static LocalDate today() {
    return LocalDate.now(SEOUL);
  }

  static TripSummary of(Trip trip, LocalDate today) {
    return new TripSummary(
        trip.getPublicId(),
        trip.getTripName(),
        trip.getDestination(),
        trip.getCoverId(),
        trip.getRoute(),
        trip.getStartDate(),
        trip.getEndDate(),
        trip.dDay(today),
        trip.getBetaCohort());
  }
}
