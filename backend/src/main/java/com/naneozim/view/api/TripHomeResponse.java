package com.naneozim.view.api;

import com.naneozim.item.api.ItemResponse;
import com.naneozim.trip.domain.BetaCohort;
import com.naneozim.trip.domain.Route;
import java.time.LocalDate;
import java.util.List;

/** openapi TripHomeResponse와 그 안의 스키마. 보는 멤버 기준으로 조립한다(ADR 0004). */
public record TripHomeResponse(
    TripSummary trip,
    MeSummary me,
    List<HomeMember> members,
    List<ItemResponse> sharedItems,
    Progress sharedProgress,
    long tripAmountWon) {

  /** betaCohort는 분류가 생기기 전에 만든 방이면 null(#707). */
  public record TripSummary(
      String id,
      String tripName,
      String destination,
      Integer coverId,
      Route route,
      LocalDate startDate,
      LocalDate endDate,
      int dDay,
      BetaCohort betaCohort) {}

  public record MeSummary(long memberId, boolean isHost) {}

  public record HomeMember(
      long memberId,
      String name,
      boolean isHost,
      Progress progress,
      boolean hasUncheckedRequired,
      boolean confirmed,
      Integer bagRemainingPercent) {}

  public record Progress(int checkedCount, int totalCount) {}
}
