package com.naneozim.onboarding.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.onboarding.application.InitialItemsChoice;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class InitialItemsController {

  private final InitialItemsChoice choice;

  InitialItemsController(InitialItemsChoice choice) {
    this.choice = choice;
  }

  /** 처음 개인 짐을 아직 고르지 않았는지와 고를 짐(S5, NT101~NT103). */
  @GetMapping("/trips/{tripId}/me/initial-items")
  InitialItemsResponse get(@AuthenticationPrincipal LoginUser user, @PathVariable long tripId) {
    return InitialItemsResponse.from(choice.get(tripId, user.userId()));
  }

  /** 고른 짐만 내 개인 짐으로 만든다(S5, S17, NT101). 이미 골랐으면 바꾸지 않고 204. */
  @PostMapping("/trips/{tripId}/me/initial-items")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void choose(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @Valid @RequestBody ChooseInitialItemsRequest body) {
    choice.choose(
        tripId, user.userId(), body.catalogItemIds(), body.manuallySelectedCatalogItemIds());
  }
}
