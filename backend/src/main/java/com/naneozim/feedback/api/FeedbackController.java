package com.naneozim.feedback.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.feedback.application.FeedbackService;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
class FeedbackController {

  private final FeedbackService feedback;

  FeedbackController(FeedbackService feedback) {
    this.feedback = feedback;
  }

  /** 의견 접수(#341). 같은 사용자가 같은 멱등키로 다시 보내면 처음 의견을 200으로. */
  @PostMapping("/feedback")
  ResponseEntity<FeedbackResponse> create(
      @AuthenticationPrincipal LoginUser user,
      @RequestHeader("Idempotency-Key") UUID key,
      @RequestBody CreateFeedbackRequest body) {
    FeedbackService.Received result = feedback.receive(user.userId(), key, body.toNewFeedback());
    return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
        .body(new FeedbackResponse(result.id()));
  }
}
