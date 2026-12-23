package com.naneozim.trip.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import java.time.LocalDate;
import java.time.ZoneId;

/** 여행방 목적지·날짜 입력 규칙(api.md 입력 규칙). 방 만들기와 처음 짐 고르기 제안이 같이 쓴다. */
public final class TripInputRules {

  /** 지난 출발일의 오늘은 Asia/Seoul 기준이다(data-model trip). */
  private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

  private TripInputRules() {}

  /** 구버전 앱에서 생략한 여행명은 허용한다. */
  public static String tripName(String name) {
    if (name == null) return null;
    String stripped = name.strip();
    if (!lengthBetween(stripped, 1, 30)) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    return stripped;
  }

  /** 앞뒤 공백을 지운 목적지. 1~20자가 아니면 400. */
  public static String destination(String destination) {
    String stripped = destination.strip();
    if (!lengthBetween(stripped, 1, 20)) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    return stripped;
  }

  /** 종료일이 출발일보다 앞서거나 출발일이 지났으면 400. */
  public static void dates(LocalDate startDate, LocalDate endDate) {
    order(startDate, endDate);
    if (startDate.isBefore(LocalDate.now(SEOUL))) {
      throw ApiException.withMessage(ErrorCode.INVALID_INPUT, "지난 날짜는 출발일로 고를 수 없어요.");
    }
  }

  /** 고칠 때의 날짜 규칙. 만들 때와 같지만, 이미 출발한 여행은 출발일을 그대로 두면 다른 것을 고칠 수 있다. */
  public static void editedDates(LocalDate current, LocalDate startDate, LocalDate endDate) {
    if (startDate.equals(current)) {
      order(startDate, endDate);
    } else {
      dates(startDate, endDate);
    }
  }

  private static void order(LocalDate startDate, LocalDate endDate) {
    if (endDate.isBefore(startDate)) {
      throw ApiException.withMessage(ErrorCode.INVALID_INPUT, "종료일은 출발일과 같거나 뒤여야 해요.");
    }
  }

  /** 길이는 코드 포인트로 센다(api.md 입력 규칙). */
  public static boolean lengthBetween(String value, int min, int max) {
    int length = value.codePointCount(0, value.length());
    return length >= min && length <= max;
  }
}
