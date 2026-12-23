package com.naneozim.member.api;

public record AiPreferencesResponse(
    Boolean textEnabled,
    Boolean photoAcknowledged,
    NoticeVersion noticeVersion,
    Available available) {
  public record NoticeVersion(int text, int photo) {}

  public record Available(boolean text, boolean photo) {}
}
