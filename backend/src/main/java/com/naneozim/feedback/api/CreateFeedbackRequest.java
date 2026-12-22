package com.naneozim.feedback.api;

import com.naneozim.feedback.application.NewFeedback;

/** openapi CreateFeedbackRequest. 분류와 범위는 서비스가 본다(없는 분류도 400 INVALID_INPUT). */
record CreateFeedbackRequest(String category, String text, String screen, String version) {

  NewFeedback toNewFeedback() {
    return new NewFeedback(category, text, screen, version);
  }

  /** 글이 로그나 오류 메시지에 찍히지 않게 한다. */
  @Override
  public String toString() {
    return "CreateFeedbackRequest[category=" + category + "]";
  }
}
