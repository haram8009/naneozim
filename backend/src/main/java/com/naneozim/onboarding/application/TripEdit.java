package com.naneozim.onboarding.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.member.application.ConfirmationRelease;
import com.naneozim.member.application.Membership;
import com.naneozim.recommendation.application.InitialPacking;
import com.naneozim.trip.application.TripInputRules;
import com.naneozim.trip.domain.Route;
import com.naneozim.trip.domain.Trip;
import com.naneozim.trip.domain.TripRepository;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 여행 정보 수정(S1, api.md 방과 멤버). 방장만 고치고 짐 목록은 그대로 둔다. 방장 넘기기·나가기와 같이 trip 행을 먼저 잠근다. 잠금 순서는 trip →
 * member다.
 */
@Service
public class TripEdit {

  private final Membership membership;
  private final TripRepository trips;
  private final ConfirmationRelease confirmations;
  private final InitialPacking initialPacking;

  TripEdit(
      Membership membership,
      TripRepository trips,
      ConfirmationRelease confirmations,
      InitialPacking initialPacking) {
    this.membership = membership;
    this.trips = trips;
    this.confirmations = confirmations;
    this.initialPacking = initialPacking;
  }

  /**
   * 노선이 바뀌면 반입 기준이 달라져 모두의 확정을 푼다. 목적지·노선·출발 월이 바뀌면 방에 남긴 여행지 추천이 맞지 않으므로 지운다. 다시 추천하지는 않는다(log
   * 12/22).
   */
  @Transactional
  public void edit(
      long tripId,
      long userId,
      String tripName,
      String destinationInput,
      Route route,
      LocalDate startDate,
      LocalDate endDate,
      boolean coverProvided,
      Integer coverId) {
    membership.requireMemberId(tripId, userId);
    Trip trip =
        trips.findForUpdate(tripId).orElseThrow(() -> ApiException.of(ErrorCode.TRIP_NOT_FOUND));
    // 잠금을 기다리는 동안 나갔거나 방장이 바뀌었을 수 있어 잠근 뒤 본다
    long me = membership.requireMemberId(tripId, userId);
    if (!Objects.equals(trip.getHostMemberId(), me)) {
      throw ApiException.withMessage(ErrorCode.FORBIDDEN, "방장만 할 수 있어요.");
    }
    if (coverProvided) {
      trip.changeCover(coverId);
      // 그림만 바꾸면 다른 탭에서 수정한 여행 정보와 확정을 그대로 둔다.
      if (destinationInput == null) return;
    }
    String destination = TripInputRules.destination(destinationInput);
    TripInputRules.editedDates(trip.getStartDate(), startDate, endDate);

    boolean routeChanged = trip.getRoute() != route;
    boolean placeChanged =
        routeChanged
            || !trip.getDestination().equals(destination)
            || !YearMonth.from(trip.getStartDate()).equals(YearMonth.from(startDate));
    trip.edit(TripInputRules.tripName(tripName), destination, route, startDate, endDate);
    if (routeChanged) {
      confirmations.releaseAll(tripId);
    }
    if (placeChanged) {
      initialPacking.forget(tripId);
    }
  }
}
