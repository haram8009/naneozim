package com.naneozim.recommendation.application;

import java.util.List;

/**
 * 이름 매칭 모델 답(CatalogPrompt.SCHEMA).
 *
 * @param kind 고르기 전에 모델이 적은 물건의 종류. 고르는 데만 쓰고 저장하거나 남기지 않는다
 */
record CatalogAnswer(String kind, List<Long> ids) {}
