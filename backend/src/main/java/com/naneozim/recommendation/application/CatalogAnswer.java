package com.naneozim.recommendation.application;

import java.util.List;

/** 이름 매칭 모델 답(CatalogPrompt.SCHEMA). */
record CatalogAnswer(List<Long> ids) {}
