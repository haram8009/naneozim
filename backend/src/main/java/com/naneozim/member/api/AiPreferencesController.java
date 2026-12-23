package com.naneozim.member.api;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.common.security.LoginUser;
import com.naneozim.member.application.AiPreferences;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
public class AiPreferencesController {
  private final AiPreferences preferences;

  AiPreferencesController(AiPreferences preferences) {
    this.preferences = preferences;
  }

  @GetMapping("/me/ai-preferences")
  AiPreferencesResponse getAiPreferences(@AuthenticationPrincipal LoginUser user) {
    return preferences.get(user.userId());
  }

  @PatchMapping("/me/ai-preferences")
  AiPreferencesResponse updateAiPreferences(
      @AuthenticationPrincipal LoginUser user, @RequestBody UpdateAiPreferencesRequest request) {
    if (!(request.enabled() instanceof Boolean enabled)
        || !(request.noticeVersion() instanceof Integer version)) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    return preferences.update(user.userId(), request.channel(), enabled, version);
  }
}
