package com.naneozim.member.api;

/**
 * GET /me 응답(openapi.yaml MeResponse).
 *
 * @param lastTripId 마지막으로 연 방. 없으면 null(키는 빼지 않는다)
 * @param email 현재 로그인에서 제공에 동의한 카카오계정 이메일. 없으면 null
 */
public record MeResponse(String lastTripId, String email) {}
