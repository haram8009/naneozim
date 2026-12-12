package com.naneozim.item.application;

import com.naneozim.item.application.PurchaseExpenses.Purchase;
import com.naneozim.item.domain.Item;
import com.naneozim.item.domain.PackingValues;
import java.util.Map;

/** 부른 사람이 보는 짐. 필수 짐이면 values는 부른 사람의 값이다. purchase는 공용 짐의 구매 지출(S21). */
public record OwnItem(Item item, PackingValues values, Purchase purchase) {

  public OwnItem(Item item, PackingValues values) {
    this(item, values, null);
  }

  public OwnItem withPurchase(Map<Long, Purchase> byItemId) {
    return new OwnItem(item, values, byItemId.get(item.getId()));
  }
}
