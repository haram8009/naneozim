package com.naneozim.feedback.application;

/** 보낸 의견 그대로. 범위는 {@link FeedbackService}가 본다. */
public record NewFeedback(String category, String text, String screen, String version) {}
