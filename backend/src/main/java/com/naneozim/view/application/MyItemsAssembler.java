package com.naneozim.view.application;

import com.naneozim.carriage.application.MyBagCheck;
import com.naneozim.carriage.application.MyBagCheck.Result;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 내 짐(api.md GET /me/items, S8·S10·S19). 반입 판정, 무게 합계, 막는 것과 경고, 허용량은 본인에게만 준다(NT78). */
@Service
public class MyItemsAssembler {

  private final MyBagCheck check;

  MyItemsAssembler(MyBagCheck check) {
    this.check = check;
  }

  /** 목록·판정·합계·확정 시각을 같은 스냅샷에서 읽는다. 멤버가 아니면 404 TRIP_NOT_FOUND. */
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Result forMe(long tripId, long userId) {
    return check.check(tripId, userId);
  }
}
