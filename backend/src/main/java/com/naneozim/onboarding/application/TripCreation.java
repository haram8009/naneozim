package com.naneozim.onboarding.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.common.security.LoginAccounts;
import com.naneozim.invite.application.InviteIssuer;
import com.naneozim.item.application.DefaultItemList;
import com.naneozim.item.application.DefaultItemList.ChosenItem;
import com.naneozim.member.domain.Member;
import com.naneozim.member.domain.MemberRepository;
import com.naneozim.recommendation.application.InitialPacking;
import com.naneozim.recommendation.application.InitialPacking.Replay;
import com.naneozim.trip.application.TripInputRules;
import com.naneozim.trip.domain.Trip;
import com.naneozim.trip.domain.TripRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 여행방 만들기(S1). 방, 방장, 초대, 처음 짐을 한 트랜잭션에서 만든다(api.md POST /trips, ADR 0007 onboarding). 처음 짐을 골랐으면
 * 고른 공용·필수 짐과 추천 상태를, 아니면 기본 목록 전부를 만든다.
 */
@Service
public class TripCreation {

  private final LoginAccounts accounts;
  private final TripCreateRequests requests;
  private final TripRepository trips;
  private final MemberRepository members;
  private final InviteIssuer invites;
  private final DefaultItemList defaults;
  private final InitialPacking initialPacking;

  TripCreation(
      LoginAccounts accounts,
      TripCreateRequests requests,
      TripRepository trips,
      MemberRepository members,
      InviteIssuer invites,
      DefaultItemList defaults,
      InitialPacking initialPacking) {
    this.accounts = accounts;
    this.requests = requests;
    this.trips = trips;
    this.members = members;
    this.invites = invites;
    this.defaults = defaults;
    this.initialPacking = initialPacking;
  }

  /** 방의 공개 ID(ADR 0009). 같은 키로 이미 만든 방이면 created가 거짓이다. */
  public record Created(String tripId, boolean created) {}

  /** key가 있으면 재전송은 값이 달라도 처음 만든 방을 준다(#749). 없으면 부를 때마다 새로 만든다. */
  @Transactional
  public Created create(long userId, UUID key, NewTrip input) {
    accounts.lock(userId);
    if (key != null) {
      Optional<String> earlier = requests.claim(userId, key);
      if (earlier.isPresent()) {
        return new Created(earlier.get(), false);
      }
    }
    String tripName = TripInputRules.tripName(input.tripName());
    String destination = TripInputRules.destination(input.destination());
    String hostName = input.hostName().strip();
    if (!TripInputRules.lengthBetween(hostName, 1, 10)) {
      throw ApiException.withMessage(ErrorCode.INVALID_INPUT, "이름은 1~10자로 써 주세요.");
    }
    TripInputRules.dates(input.startDate(), input.endDate());
    // 고른 짐은 방을 만들기 전에 검사한다. 저장된 결과로만 다시 만들고 AI는 부르지 않는다(api.md POST /trips 덧붙임)
    Replay replay = null;
    List<ChosenItem> chosen = null;
    if (input.initialCatalogItemIds() != null) {
      replay =
          initialPacking.replay(destination, input.route(), input.startDate(), input.endDate());
      chosen =
          replay.pick(input.initialCatalogItemIds()).stream()
              .map(line -> new ChosenItem(line.catalogItemId(), line.category(), line.quantity()))
              .toList();
    }

    // trip(방장 없이) → 방장 member → host_member_id 순서(data-model trip)
    Trip trip =
        trips.save(
            new Trip(
                tripName,
                destination,
                input.route(),
                input.startDate(),
                input.endDate(),
                input.betaCohort(),
                input.coverId()));
    Member host = new Member(trip.getId(), userId, hostName);
    if (replay == null) {
      // 옛 방 만들기는 방장의 개인 짐 기본 목록을 바로 만든다. 고르면 방장도 방을 만든 뒤 고른다(log 12/21 처음 짐 고르기 API)
      host.markInitialItemsChosen();
    }
    host = members.save(host);
    trip.assignHost(host.getId());
    // 기본 목록은 SQL로 trip 행을 읽으므로 먼저 넣는다
    trips.flush();
    if (key != null) {
      requests.complete(userId, key, trip.getId());
    }

    invites.issue(trip.getId());
    if (replay == null) {
      defaults.createForTrip(trip.getId(), host.getId());
    } else {
      defaults.createChosenForTrip(trip.getId(), host.getId(), chosen);
      initialPacking.record(trip.getId(), replay);
    }
    return new Created(trip.getPublicId(), true);
  }
}
