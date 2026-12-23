package com.naneozim.onboarding.application;

import com.naneozim.trip.domain.BetaCohort;
import com.naneozim.trip.domain.Route;
import java.time.LocalDate;
import java.util.List;

/**
 * 여행방 만들기 입력. tripName, coverId와 initialCatalogItemIds 말고는 null이 아니다(요청 검증).
 *
 * @param initialCatalogItemIds 처음 짐 고르기에서 고른 공용·필수 짐. null이면 기본 목록 전부
 * @param betaCohort 요청에 없으면 REAL
 */
public record NewTrip(
    String tripName,
    String destination,
    Route route,
    LocalDate startDate,
    LocalDate endDate,
    String hostName,
    Integer coverId,
    List<Long> initialCatalogItemIds,
    BetaCohort betaCohort) {}
