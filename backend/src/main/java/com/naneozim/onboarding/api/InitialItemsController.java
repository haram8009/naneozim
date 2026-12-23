package com.naneozim.onboarding.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.favorite.api.FavoriteCopiesResponse;
import com.naneozim.favorite.api.FavoriteCopyRow;
import com.naneozim.favorite.application.FavoriteCopies.Result;
import com.naneozim.favorite.application.FavoriteCopies.Row;
import com.naneozim.item.application.SaveCarriage;
import com.naneozim.onboarding.application.InitialItemsChoice;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class InitialItemsController {

  private final InitialItemsChoice choice;
  private final SaveCarriage carriage;

  InitialItemsController(InitialItemsChoice choice, SaveCarriage carriage) {
    this.choice = choice;
    this.carriage = carriage;
  }

  /** 처음 개인 짐을 아직 고르지 않았는지와 고를 짐(S5, NT101~NT103). */
  @GetMapping("/trips/{tripId}/me/initial-items")
  InitialItemsResponse get(@AuthenticationPrincipal LoginUser user, @PathVariable long tripId) {
    return InitialItemsResponse.from(choice.get(tripId, user.userId()));
  }

  /** 고른 짐만 내 개인 짐으로 만든다(S5, S17, NT101). 이미 골랐으면 바꾸지 않고 204. 저장한 짐을 함께 보냈으면 200과 그 행의 결과(S28). */
  @PostMapping("/trips/{tripId}/me/initial-items")
  ResponseEntity<FavoriteCopiesResponse> choose(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @Valid @RequestBody ChooseInitialItemsRequest body) {
    List<Row> favorites =
        body.favorites() == null ? null : FavoriteCopyRow.toRows(body.favorites());
    List<Result> results =
        choice.choose(
            tripId,
            user.userId(),
            body.catalogItemIds(),
            body.manuallySelectedCatalogItemIds(),
            favorites);
    return favorites == null
        ? ResponseEntity.noContent().build()
        : ResponseEntity.ok(FavoriteCopiesResponse.of(tripId, user.userId(), results, carriage));
  }
}
