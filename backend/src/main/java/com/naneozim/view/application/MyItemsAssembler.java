package com.naneozim.view.application;

import com.naneozim.baggage.application.BaggageService;
import com.naneozim.baggage.domain.BaggageValues;
import com.naneozim.carriage.application.CarriageCheck;
import com.naneozim.carriage.application.Verdict;
import com.naneozim.item.application.MyItems;
import com.naneozim.item.application.OwnItem;
import com.naneozim.item.domain.ItemLocation;
import com.naneozim.member.application.Membership;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 내 짐(api.md GET /me/items, S8·S10·S19). 반입 판정과 허용량은 본인에게만 준다(NT78). */
@Service
public class MyItemsAssembler {

  private final MyItems myItems;
  private final Membership membership;
  private final BaggageService baggage;
  private final CarriageCheck carriage;

  MyItemsAssembler(
      MyItems myItems, Membership membership, BaggageService baggage, CarriageCheck carriage) {
    this.myItems = myItems;
    this.membership = membership;
    this.baggage = baggage;
    this.carriage = carriage;
  }

  /** baggage는 허용량을 정하지 않았으면 null. carriage는 짐 ID → 위치별 판정이고, 항공편 없음이면 null(검사하지 않는다). */
  public record MyItemsView(
      List<OwnItem> items, BaggageValues baggage, Map<Long, Map<ItemLocation, Verdict>> carriage) {}

  /** 멤버가 아니면 404 TRIP_NOT_FOUND. */
  @Transactional(readOnly = true)
  public MyItemsView forMe(long tripId, long userId) {
    List<OwnItem> items = myItems.list(tripId, userId);
    BaggageValues values = baggage.find(membership.requireMemberId(tripId, userId)).orElse(null);
    boolean noFlight = values != null && values.noFlight();
    return new MyItemsView(items, values, noFlight ? null : carriage.judge(tripId, items));
  }
}
