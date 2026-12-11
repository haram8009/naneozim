package com.naneozim.view.application;

import com.naneozim.item.application.OwnItem;
import java.util.List;

/** 다른 멤버의 짐(api.md 짐, S17). 비공개 짐은 무게 합계만 담는다. 공개 짐과 필수 짐의 체크는 담지 않는다(NT37). 허용량은 #28에서 덧붙인다. */
public record MemberItems(
    List<OwnItem> sharedItems,
    List<Visible> visibleItems,
    int privateWeightG,
    List<String> uncheckedRequiredItemNames,
    int checkedCount,
    int totalCount,
    boolean confirmed) {

  /** 공개한 개인 짐. 체크 여부는 담지 않는다. */
  public record Visible(String name, int quantity, Integer weightG) {}
}
