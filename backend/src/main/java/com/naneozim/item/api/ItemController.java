package com.naneozim.item.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.item.application.ItemChecker;
import com.naneozim.item.application.ItemService;
import com.naneozim.item.application.ItemUpdater;
import com.naneozim.item.application.SharedItemAssigner;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ItemController {

  private final ItemService items;
  private final ItemUpdater updater;
  private final SharedItemAssigner assigner;
  private final ItemChecker checker;

  ItemController(
      ItemService items, ItemUpdater updater, SharedItemAssigner assigner, ItemChecker checker) {
    this.items = items;
    this.updater = updater;
    this.assigner = assigner;
    this.checker = checker;
  }

  @PostMapping("/trips/{tripId}/items")
  @ResponseStatus(HttpStatus.CREATED)
  ItemResponse create(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @Valid @RequestBody CreateItemRequest body) {
    return ItemResponse.of(items.create(tripId, user.userId(), body.toNewItem()));
  }

  /** 짐 수정(S5, NT15, NT16, NT19). 409의 latest는 부른 사람이 보는 지금 짐이다. */
  @PatchMapping("/trips/{tripId}/items/{itemId}")
  ItemResponse update(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @PathVariable long itemId,
      @Valid @RequestBody UpdateItemRequest body) {
    return ItemResponse.of(
        updater.update(tripId, user.userId(), itemId, body.toChange(), ItemResponse::of));
  }

  /** 짐 삭제(S5, NT15, NT16). */
  @DeleteMapping("/trips/{tripId}/items/{itemId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void delete(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @PathVariable long itemId) {
    items.delete(tripId, user.userId(), itemId);
  }

  /** 공용 짐 담당자 정하기(S6, NT30, NT31, NT33). 409의 latest는 부른 사람이 보는 지금 짐이다. */
  @PostMapping("/trips/{tripId}/items/{itemId}/assignee")
  ItemResponse assign(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @PathVariable long itemId,
      @Valid @RequestBody AssignItemRequest body) {
    return ItemResponse.of(
        assigner.assign(
            tripId,
            user.userId(),
            itemId,
            body.assigneeMemberId(),
            body.version(),
            ItemResponse::of));
  }

  /** 짐 체크(S8, NT37). 공용 짐이면 담당자만, 미정이면 체크한 사람이 담당자가 된다(S6, NT76·NT77). */
  @PostMapping("/trips/{tripId}/items/{itemId}/check")
  ItemResponse check(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @PathVariable long itemId,
      @Valid @RequestBody CheckItemRequest body) {
    return ItemResponse.of(
        checker.check(
            tripId, user.userId(), itemId, body.checked(), body.version(), ItemResponse::of));
  }
}
