package com.naneozim.view.application;

import com.naneozim.carriage.application.MyBagCheck;
import com.naneozim.carriage.application.MyBagCheck.Result;
import com.naneozim.trip.domain.BetaCohort;
import com.naneozim.trip.domain.TripRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 내 짐(api.md GET /me/items, S8·S10·S19). 반입 판정, 무게 합계, 막는 것과 경고, 허용량은 본인에게만 준다(NT78). */
@Service
public class MyItemsAssembler {

  private final MyBagCheck check;
  private final TripRepository trips;

  MyItemsAssembler(MyBagCheck check, TripRepository trips) {
    this.check = check;
    this.trips = trips;
  }

  /** betaCohort는 분류가 생기기 전에 만든 방이면 null(#707). */
  public record MyItemsView(Result bag, BetaCohort betaCohort) {}

  /** 목록·판정·합계·확정 시각을 같은 스냅샷에서 읽는다. 멤버가 아니면 404 TRIP_NOT_FOUND. */
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public MyItemsView forMe(long tripId, long userId) {
    // 멤버인지는 여기서 먼저 본다. 아니면 404로 끝나 분류를 읽지 않는다
    Result bag = check.check(tripId, userId);
    return new MyItemsView(bag, trips.findById(tripId).orElseThrow().getBetaCohort());
  }
}
