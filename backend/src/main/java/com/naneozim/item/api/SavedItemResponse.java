package com.naneozim.item.api;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.util.List;

/**
 * openapi SavedItemResponse. 저장한 짐과 저장 뒤의 반입 사유 코드(S25). findings는 부른 사람이 챙기지 않는 짐과 항공편 없음이면
 * null이다.
 */
public record SavedItemResponse(@JsonUnwrapped ItemResponse item, List<String> findings) {}
