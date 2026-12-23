package com.naneozim.member.api;

public record AiPreferencesResponse(
    Boolean textEnabled, Boolean photoAcknowledged, NoticeVersion noticeVersion) {
  public record NoticeVersion(int text, int photo) {}
}
