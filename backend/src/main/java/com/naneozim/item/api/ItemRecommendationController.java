package com.naneozim.item.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.item.application.ItemRecommendations;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/trips/{tripId}/me/item-recommendations")
record ItemRecommendationController(ItemRecommendations service) {
  @GetMapping
  ItemRecommendationsResponse preview(
      @PathVariable long tripId, @AuthenticationPrincipal LoginUser user) {
    return new ItemRecommendationsResponse(service.preview(tripId, user.userId()));
  }

  @PostMapping
  ItemRecommendationsResponse process(
      @PathVariable long tripId,
      @AuthenticationPrincipal LoginUser user,
      @Valid @RequestBody ItemRecommendationRequest request) {
    return new ItemRecommendationsResponse(service.process(tripId, user.userId(), request.rows()));
  }
}
