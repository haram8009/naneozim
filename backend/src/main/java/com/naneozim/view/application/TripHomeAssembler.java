package com.naneozim.view.application;

import com.naneozim.item.api.ItemResponse;
import com.naneozim.item.application.OwnItem;
import com.naneozim.item.domain.ItemRepository;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 여행방 홈 조립기(ADR 0004, api.md GET /trips/{t}). 멤버 카드의 준비 줄(#32), 가방 남은 정도(#28), 여행 금액(#36), 공용 짐의 구매
 * 지출(#34)은 그 이슈에서 채우고, 그 전에는 명세의 필수 키를 비어 있는 값으로 둔다.
 */
@Service
public class TripHomeAssembler {

  /** D-day의 오늘은 Asia/Seoul 기준이다(data-model trip). */
  private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

  private static final Progress NO_PROGRESS = new Progress(0, 0);

  private final Membership membership;
  private final TripRepository trips;
  private final MemberRepository members;
  private final ItemRepository items;

  TripHomeAssembler(
      Membership membership, TripRepository trips, MemberRepository members, ItemRepository items) {
    this.membership = membership;
    this.trips = trips;
    this.members = members;
    this.items = items;
  }

  @Transactional(readOnly = true)
  public TripHomeResponse assemble(long tripId, long userId) {
    long viewerId = membership.requireMemberId(tripId, userId);
    Trip trip = trips.getReferenceById(tripId);
    long hostId = trip.getHostMemberId() == null ? -1 : trip.getHostMemberId();

    List<HomeMember> memberCards =
        members.findByTripIdAndLeftAtIsNullOrderByJoinedAtAscIdAsc(tripId).stream()
            .map(
                m ->
                    new HomeMember(
                        m.getId(),
                        m.getName(),
                        m.getId() == hostId,
                        NO_PROGRESS,
                        false,
                        m.isConfirmed(),
                        null))
            .toList();
    List<ItemResponse> shared =
        items.findShared(tripId).stream()
            .map(s -> ItemResponse.of(new OwnItem(s, s.getValues())))
            .toList();
    int checked = (int) shared.stream().filter(ItemResponse::checked).count();

    return new TripHomeResponse(
        new TripSummary(
            trip.getId(),
            trip.getDestination(),
            trip.getRoute(),
            trip.getStartDate(),
            trip.getEndDate(),
            trip.dDay(LocalDate.now(SEOUL))),
        new MeSummary(viewerId, viewerId == hostId),
        memberCards,
        shared,
        new Progress(checked, shared.size()),
        0);
  }
}
