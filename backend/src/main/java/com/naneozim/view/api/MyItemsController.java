package com.naneozim.view.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.item.api.ItemResponse;
import com.naneozim.item.application.MyItems;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
class MyItemsController {

  private final MyItems myItems;

  MyItemsController(MyItems myItems) {
    this.myItems = myItems;
  }

  /** 내 짐(S8, NT34). 화면이 보이는 동안 5초마다 부른다(ADR 0005). */
  @GetMapping("/trips/{tripId}/me/items")
  MyItemsResponse getMyItems(@AuthenticationPrincipal LoginUser user, @PathVariable long tripId) {
    return MyItemsResponse.of(
        myItems.list(tripId, user.userId()).stream().map(ItemResponse::of).toList());
  }
}
