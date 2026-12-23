package com.naneozim.favorite.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.favorite.application.RecommendationExclusions;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 추천 제외 목록의 조회와 해제(S28, F-02-08). 로그인한 계정의 것만 다룬다. */
@RestController
class RecommendationExclusionController {

  private final RecommendationExclusions exclusions;

  RecommendationExclusionController(RecommendationExclusions exclusions) {
    this.exclusions = exclusions;
  }

  @GetMapping("/me/recommendation-exclusions")
  RecommendationExclusionsResponse list(@AuthenticationPrincipal LoginUser user) {
    return new RecommendationExclusionsResponse(
        exclusions.list(user.userId()).stream().map(RecommendationExclusionResponse::of).toList());
  }

  @DeleteMapping("/me/recommendation-exclusions/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void release(@AuthenticationPrincipal LoginUser user, @PathVariable long id) {
    exclusions.release(user.userId(), id);
  }
}
