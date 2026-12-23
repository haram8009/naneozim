package com.naneozim.member.api;

// 숫자나 문자열이 자동으로 동의(true)로 변환되지 않게 JSON 원래 타입을 검사한다.
public record UpdateAiPreferencesRequest(String channel, Object enabled, Object noticeVersion) {}
