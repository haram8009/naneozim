package com.naneozim.onboarding.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.item.application.DefaultItemList;
import com.naneozim.item.application.DefaultItemList.ChosenPersonalItem;
import com.naneozim.member.application.Membership;
import com.naneozim.member.domain.MemberRepository;
import com.naneozim.recommendation.application.InitialPacking;
import com.naneozim.recommendation.application.SuggestedLine;
import com.naneozim.trip.domain.TripRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 처음 개인 짐 고르기(S5, NT101~NT103, api.md GET·POST /trips/{t}/me/initial-items). 방에 남긴 추천으로 고를 짐을 만들고,
 * 고른 짐만 비공개·체크 안 된 개인 짐으로 만든다. AI는 부르지 않는다.
 */
@Service
public class InitialItemsChoice {

  private final Membership membership;
  private final TripRepository trips;
  private final MemberRepository members;
  private final InitialPacking initialPacking;
  private final DefaultItemList defaults;

  InitialItemsChoice(
      Membership membership,
      TripRepository trips,
      MemberRepository members,
      InitialPacking initialPacking,
      DefaultItemList defaults) {
    this.membership = membership;
    this.trips = trips;
    this.members = members;
    this.initialPacking = initialPacking;
    this.defaults = defaults;
  }

  /** pending이 false면 items는 비어 있다. */
  public record Choices(boolean pending, List<SuggestedLine> items) {}

  /** 멤버가 아니거나 나간 멤버면 404 TRIP_NOT_FOUND. */
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Choices get(long tripId, long userId) {
    long memberId = membership.requireMemberId(tripId, userId);
    if (members.hasChosenInitialItems(memberId)) {
      return new Choices(false, List.of());
    }
    return new Choices(true, initialPacking.personal(tripId).items());
  }

  /**
   * 고른 짐만 내 개인 짐으로 만들고 고른 때를 적는다. 이미 골랐으면 아무것도 바꾸지 않는다. 고를 짐에 없는 품목이 있으면 400. 잠금 순서 trip → member →
   * item(backend/CLAUDE.md): 나가기가 trip을 먼저 잠그므로 같은 순서로 잠근다.
   */
  @Transactional
  public void choose(long tripId, long userId, List<Long> catalogItemIds, List<Long> manual) {
    membership.requireMemberId(tripId, userId);
    trips.findForUpdate(tripId).orElseThrow(() -> ApiException.of(ErrorCode.TRIP_NOT_FOUND));
    // 잠금을 기다리는 동안 나갔을 수 있어 잠근 뒤 다시 본다. 두 번 보내면 뒤 요청은 앞 요청의 커밋을 본다
    long memberId =
        members
            .lockActiveForUpdate(tripId, userId)
            .orElseThrow(() -> ApiException.of(ErrorCode.TRIP_NOT_FOUND));
    if (members.markInitialItemsChosen(memberId, Instant.now()) == 0) {
      return;
    }
    if (manual != null && !catalogItemIds.containsAll(manual)) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    List<ChosenPersonalItem> chosen =
        initialPacking.personal(tripId).pick(catalogItemIds).stream()
            .map(
                line ->
                    new ChosenPersonalItem(
                        line.catalogItemId(),
                        line.quantity(),
                        line.recommended()
                            ? "SUGGESTED"
                            : manual != null && manual.contains(line.catalogItemId())
                                ? "DEFAULT_DIRECT"
                                : "DEFAULT_AUTO"))
            .toList();
    defaults.createChosenPersonal(tripId, memberId, chosen);
  }
}
