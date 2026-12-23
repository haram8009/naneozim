package com.naneozim.view.application;

import com.naneozim.member.domain.MemberRepository;
import com.naneozim.view.api.MyTripsResponse;
import com.naneozim.view.api.MyTripsResponse.MyTrip;
import java.time.LocalDate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 내 여행 목록 조립기(#425). 나가지 않았고 닫히지 않은 방을 홈과 같은 요약으로 준다. */
@Service
public class MyTripsAssembler {

  private final MemberRepository members;

  MyTripsAssembler(MemberRepository members) {
    this.members = members;
  }

  @Transactional(readOnly = true)
  public MyTripsResponse assemble(long userId) {
    LocalDate today = TripSummaries.today();
    return new MyTripsResponse(
        members.findOpenTrips(userId).stream()
            .map(
                row ->
                    new MyTrip(
                        TripSummaries.of(row.trip(), today),
                        Math.toIntExact(row.memberCount()),
                        row.isHost()))
            .toList());
  }
}
