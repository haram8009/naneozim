package com.naneozim.member.api;

/**
 * GET /me 응답(openapi.yaml MeResponse).
 *
 * @param lastTripId 마지막으로 연 방. 없으면 null(키는 빼지 않는다)
 */
public record MeResponse(String lastTripId) {}
