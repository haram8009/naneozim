package com.naneozim.favorite.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.favorite.application.FavoriteCopies;
import com.naneozim.item.application.SaveCarriage;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
class FavoriteCopyController {

  private final FavoriteCopies copies;
  private final SaveCarriage carriage;

  FavoriteCopyController(FavoriteCopies copies, SaveCarriage carriage) {
    this.copies = copies;
    this.carriage = carriage;
  }

  /** openapi AddFavoriteItemsToTripRequest. */
  record AddFavoriteItemsToTripRequest(
      @NotNull @Size(min = 1, max = 50) List<@NotNull @Valid FavoriteCopyRow> rows) {}

  /** 자주 챙기는 짐을 여행에 다시 추가한다(S28 F-02-07). 실패한 행은 200의 결과로 알린다. */
  @PostMapping("/trips/{tripId}/items/batch")
  FavoriteCopiesResponse add(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @RequestHeader("Idempotency-Key") UUID key,
      @Valid @RequestBody AddFavoriteItemsToTripRequest body) {
    return FavoriteCopiesResponse.of(
        tripId,
        user.userId(),
        copies.add(tripId, user.userId(), key, FavoriteCopyRow.toRows(body.rows())),
        carriage);
  }
}
