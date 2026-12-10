package com.naneozim.common.error;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 모든 4xx·5xx의 본문(openapi.yaml ErrorResponse, 409는 ItemConflictResponse 등).
 *
 * @param message 화면에 그대로 보여도 되는 해요체 문장
 * @param latest 409일 때만. 짐·지출 충돌은 최신 값(조립기가 만든 응답 DTO), 확정 막힘은 막는 것 목록. 없으면 본문에 넣지 않는다
 */
public record ErrorResponse(
    ErrorCode code, String message, @JsonInclude(JsonInclude.Include.NON_NULL) Object latest) {}
