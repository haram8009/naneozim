package com.naneozim.recommendation.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.recommendation.application.CatalogSuggestions;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class CatalogSuggestionController {

  private final CatalogSuggestions suggestions;

  CatalogSuggestionController(CatalogSuggestions suggestions) {
    this.suggestions = suggestions;
  }

  /** 비슷한 품목 찾기(AI·N, S10, NT105~NT108). 실패해도 200과 상태를 준다. */
  @PostMapping("/trips/{tripId}/catalog-suggestions")
  CatalogSuggestionResponse suggest(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @Valid @RequestBody CatalogSuggestionRequest body) {
    return CatalogSuggestionResponse.from(
        suggestions.suggest(tripId, user.userId(), body.name(), body.externalProcessing()));
  }
}
