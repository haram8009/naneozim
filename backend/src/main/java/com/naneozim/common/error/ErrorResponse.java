package com.naneozim.common.error;

/**
 * 모든 4xx·5xx의 본문(openapi.yaml ErrorResponse).
 *
 * @param message 화면에 그대로 보여도 되는 해요체 문장
 * @param latest 409일 때만. 최신 값(조립기가 만든 응답 DTO)
 */
public record ErrorResponse(ErrorCode code, String message, Object latest) {}
