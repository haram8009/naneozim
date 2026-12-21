package com.naneozim.view.application;

import com.naneozim.carriage.application.BagStatuses;
import com.naneozim.carriage.application.BagStatuses.BagStatus;
import com.naneozim.expense.application.ExpenseQuery;
import com.naneozim.item.api.ItemResponse;
import com.naneozim.item.application.PackingProgress;
import com.naneozim.item.application.PackingProgress.MemberProgress;
import com.naneozim.item.application.SharedItems;
import com.naneozim.member.application.Membership;
import com.naneozim.member.domain.MemberRepository;
import com.naneozim.trip.domain.Trip;
import com.naneozim.trip.domain.TripRepository;
import com.naneozim.view.api.TripHomeResponse;
import com.naneozim.view.api.TripHomeResponse.HomeMember;
import com.naneozim.view.api.TripHomeResponse.MeSummary;
import com.naneozim.view.api.TripHomeResponse.Progress;
import com.naneozim.view.api.TripHomeResponse.TripSummary;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 여행방 홈 조립기(ADR 0004, api.md GET /trips/{t}). 멤버 카드의 진행률·필수 미체크(S8), 가방 남은 정도(S18), 여행 금액(S11)은 각
 * 패키지의 조회를 부른다. 공용 짐과 그 챙긴 수(담당·구매 '홈 덧붙임')는 모든 멤버에게 공개이고, 구매 지출의 canDelete만 보는 사람 기준이다.
 */
@Service
public class TripHomeAssembler {

  /** D-day의 오늘은 Asia/Seoul 기준이다(data-model trip). */
  private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

  private static final MemberProgress NO_ITEMS = new MemberProgress(0, 0, false);

  private static final BagStatus NO_BAG = new BagStatus(null, null);

  private final Membership membership;
  private final TripRepository trips;
  private final MemberRepository members;
  private final PackingProgress progress;
  private final BagStatuses bags;
  private final ExpenseQuery expenses;
  private final SharedItems sharedItems;

  TripHomeAssembler(
      Membership membership,
      TripRepository trips,
      MemberRepository members,
      PackingProgress progress,
      BagStatuses bags,
      ExpenseQuery expenses,
      SharedItems sharedItems) {
    this.membership = membership;
    this.trips = trips;
    this.members = members;
    this.progress = progress;
    this.bags = bags;
    this.expenses = expenses;
    this.sharedItems = sharedItems;
  }

  /** 멤버 목록과 멤버별 조회를 한 스냅샷에서 읽어, 그 사이 참여·나감이 있어도 카드와 값이 어긋나지 않게 한다. */
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public TripHomeResponse assemble(long tripId, long userId) {
    long viewerId = membership.requireMemberId(tripId, userId);
    Trip trip = trips.getReferenceById(tripId);
    long hostId = trip.getHostMemberId() == null ? -1 : trip.getHostMemberId();
    Map<Long, MemberProgress> progressByMember = progress.forTrip(tripId);
    Map<Long, BagStatus> bagByMember = bags.byMember(tripId);
    SharedItems.Summary shared = sharedItems.of(tripId, viewerId);

    List<HomeMember> memberCards =
        members.findByTripIdAndLeftAtIsNullOrderByJoinedAtAscIdAsc(tripId).stream()
            .map(
                m -> {
                  MemberProgress p = progressByMember.getOrDefault(m.getId(), NO_ITEMS);
                  return new HomeMember(
                      m.getId(),
                      m.getName(),
                      m.getId() == hostId,
                      new Progress(p.checkedCount(), p.totalCount()),
                      p.hasUncheckedRequired(),
                      m.isConfirmed(),
                      bagByMember.getOrDefault(m.getId(), NO_BAG).remainingPercent());
                })
            .toList();

    return new TripHomeResponse(
        new TripSummary(
            trip.getPublicId(),
            trip.getDestination(),
            trip.getRoute(),
            trip.getStartDate(),
            trip.getEndDate(),
            trip.dDay(LocalDate.now(SEOUL))),
        new MeSummary(viewerId, viewerId == hostId),
        memberCards,
        shared.items().stream().map(ItemResponse::of).toList(),
        new Progress(shared.checkedCount(), shared.totalCount()),
        expenses.tripAmountWon(tripId));
  }
}
