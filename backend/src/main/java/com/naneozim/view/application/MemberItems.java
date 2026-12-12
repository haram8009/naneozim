package com.naneozim.view.application;

import com.naneozim.carriage.application.BagStatuses.Allowance;
import com.naneozim.item.application.OwnItem;
import java.util.List;

/**
 * 다른 멤버의 짐(api.md 짐, S17). 비공개 짐은 무게 합계만 담는다. 공개 짐과 필수 짐의 체크는 담지 않는다(NT37). 허용량은 정하지 않았으면 null이고 가방
 * 무게는 없다(S18, NT78).
 */
public record MemberItems(
    List<OwnItem> sharedItems,
    List<Visible> visibleItems,
    int privateWeightG,
    List<String> uncheckedRequiredItemNames,
    int checkedCount,
    int totalCount,
    boolean confirmed,
    Allowance allowance) {

  /** 공개한 개인 짐. 체크 여부는 담지 않는다. */
  public record Visible(String name, int quantity, Integer weightG) {}
}
