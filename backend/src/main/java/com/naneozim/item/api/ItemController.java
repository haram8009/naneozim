package com.naneozim.item.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.item.application.ItemService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ItemController {

  private final ItemService items;

  ItemController(ItemService items) {
    this.items = items;
  }

  @PostMapping("/trips/{tripId}/items")
  @ResponseStatus(HttpStatus.CREATED)
  ItemResponse create(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @Valid @RequestBody CreateItemRequest body) {
    return ItemResponse.of(items.create(tripId, user.userId(), body.toNewItem()));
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
}
