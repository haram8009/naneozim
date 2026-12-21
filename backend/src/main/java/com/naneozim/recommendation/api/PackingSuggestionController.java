package com.naneozim.recommendation.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.recommendation.application.PackingSuggestions;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class PackingSuggestionController {

  private final PackingSuggestions suggestions;

  PackingSuggestionController(PackingSuggestions suggestions) {
    this.suggestions = suggestions;
  }

  /** 처음 짐 고르기 제안(S5, NT98~NT100). 추천을 못 만들어도 200과 상태, 기본 짐을 준다. */
  @PostMapping("/packing-suggestions")
  PackingSuggestionResponse suggest(
      @AuthenticationPrincipal LoginUser user, @Valid @RequestBody PackingSuggestionRequest body) {
    return PackingSuggestionResponse.from(
        suggestions.suggest(
            user.userId(),
            body.destination(),
            body.route(),
            body.startDate(),
            body.endDate(),
            body.isRetry()));
  }
}
