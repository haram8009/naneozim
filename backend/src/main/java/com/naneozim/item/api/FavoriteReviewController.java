package com.naneozim.item.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.item.application.FavoriteReview;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/trips/{tripId}/me")
record FavoriteReviewController(FavoriteReview review) {
  @GetMapping("/favorite-candidates")
  FavoriteCandidatesResponse list(
      @PathVariable long tripId,
      @AuthenticationPrincipal LoginUser user,
      @RequestParam(defaultValue = "false") boolean manual) {
    return review.list(tripId, user.userId(), manual);
  }

  @PostMapping("/favorite-review")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void save(
      @PathVariable long tripId,
      @AuthenticationPrincipal LoginUser user,
      @Valid @RequestBody FavoriteReviewRequest request) {
    review.save(tripId, user.userId(), request);
  }
}
