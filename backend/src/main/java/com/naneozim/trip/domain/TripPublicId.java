package com.naneozim.trip.domain;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * 여행방 공개 ID(ADR 0009). 무작위 9바이트(72비트)를 base64url로 쓴 12자다. 비밀이 아니라 멤버 확인이 막으므로 초대 토큰만큼 길지 않고, 겹칠 확률이
 * 아주 작아 다시 뽑지 않는다(UNIQUE가 마지막으로 막는다).
 */
public final class TripPublicId {

  private static final SecureRandom RANDOM = new SecureRandom();
  private static final Pattern SHAPE = Pattern.compile("[A-Za-z0-9_-]{12}");

  private TripPublicId() {}

  static String next() {
    byte[] bytes = new byte[9];
    RANDOM.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  /** 공개 ID 모양인지. 아니면 찾아보지 않고 없는 방으로 다룬다. */
  public static boolean isWellFormed(String value) {
    return value != null && SHAPE.matcher(value).matches();
  }
}
