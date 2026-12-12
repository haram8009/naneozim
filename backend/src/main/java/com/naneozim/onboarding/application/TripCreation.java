package com.naneozim.onboarding.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.invite.application.InviteIssuer;
import com.naneozim.item.application.DefaultItemList;
import com.naneozim.member.domain.Member;
import com.naneozim.member.domain.MemberRepository;
import com.naneozim.trip.domain.Trip;
import com.naneozim.trip.domain.TripRepository;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 여행방 만들기(S1). 방, 방장, 초대, 기본 목록을 한 트랜잭션에서 만든다(api.md POST /trips, ADR 0007 onboarding). */
@Service
public class TripCreation {

  /** 지난 출발일의 오늘은 Asia/Seoul 기준이다(data-model trip). */
  private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

  private final TripRepository trips;
  private final MemberRepository members;
  private final InviteIssuer invites;
  private final DefaultItemList defaults;

  TripCreation(
      TripRepository trips,
      MemberRepository members,
      InviteIssuer invites,
      DefaultItemList defaults) {
    this.trips = trips;
    this.members = members;
    this.invites = invites;
    this.defaults = defaults;
  }

  /** 만든 방의 ID. */
  @Transactional
  public long create(long userId, NewTrip input) {
    String destination = input.destination().strip();
    String hostName = input.hostName().strip();
    if (!lengthBetween(destination, 1, 20)) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    if (!lengthBetween(hostName, 1, 10)) {
      throw ApiException.withMessage(ErrorCode.INVALID_INPUT, "이름은 1~10자로 써 주세요.");
    }
    if (input.endDate().isBefore(input.startDate())) {
      throw ApiException.withMessage(ErrorCode.INVALID_INPUT, "종료일은 출발일과 같거나 뒤여야 해요.");
    }
    if (input.startDate().isBefore(LocalDate.now(SEOUL))) {
      throw ApiException.withMessage(ErrorCode.INVALID_INPUT, "지난 날짜는 출발일로 고를 수 없어요.");
    }

    // trip(방장 없이) → 방장 member → host_member_id 순서(data-model trip)
    Trip trip =
        trips.save(new Trip(destination, input.route(), input.startDate(), input.endDate()));
    Member host = members.save(new Member(trip.getId(), userId, hostName));
    trip.assignHost(host.getId());
    // 기본 목록은 SQL로 trip 행을 읽으므로 먼저 넣는다
    trips.flush();

    invites.issue(trip.getId());
    defaults.createForTrip(trip.getId(), host.getId());
    return trip.getId();
  }

  /** 길이는 코드 포인트로 센다(api.md 입력 규칙). */
  private static boolean lengthBetween(String value, int min, int max) {
    int length = value.codePointCount(0, value.length());
    return length >= min && length <= max;
  }
}
