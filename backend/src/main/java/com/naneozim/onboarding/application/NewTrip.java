package com.naneozim.onboarding.application;

import com.naneozim.trip.domain.Route;
import java.time.LocalDate;

/** 여행방 만들기 입력. 모든 값이 null이 아니다(요청 검증). */
public record NewTrip(
    String destination, Route route, LocalDate startDate, LocalDate endDate, String hostName) {}
