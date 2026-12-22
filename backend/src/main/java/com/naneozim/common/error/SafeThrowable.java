package com.naneozim.common.error;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.StringJoiner;

/**
 * 예외를 메시지 없이 적는다(#344, privacy-beta 오류 기록). 메시지에는 SQL DETAIL의 행 값, 입력 원문, 외부 응답이 실릴 수 있어 종류와 스택 위치만
 * 남긴다.
 */
public final class SafeThrowable {

  private static final int MAX_CAUSES = 10;
  private static final int MAX_FRAMES = 20;

  private SafeThrowable() {}

  /** 원인까지의 예외 종류. 예: {@code KakaoLoginException <- NumberFormatException}. */
  public static String types(Throwable e) {
    StringJoiner joined = new StringJoiner(" <- ");
    for (Throwable t : chain(e)) {
      joined.add(t.getClass().getSimpleName());
    }
    return joined.toString();
  }

  /**
   * 원인마다 종류와 스택 위치. 위치는 우리 코드(com.naneozim)의 줄과 각 예외가 난 첫 줄만 적는다. 라이브러리 줄은 길기만 하고 원인을 찾는 데는 우리 코드의
   * 위치면 된다.
   */
  public static String describe(Throwable e) {
    StringBuilder out = new StringBuilder();
    boolean first = true;
    for (Throwable t : chain(e)) {
      out.append(first ? "" : "\ncaused by ").append(t.getClass().getName());
      first = false;
      StackTraceElement[] frames = t.getStackTrace();
      int written = 0;
      for (int i = 0; i < frames.length && written < MAX_FRAMES; i++) {
        if (i == 0 || frames[i].getClassName().startsWith("com.naneozim.")) {
          out.append("\n\tat ").append(frames[i]);
          written++;
        }
      }
    }
    return out.toString();
  }

  private static Iterable<Throwable> chain(Throwable e) {
    Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    java.util.List<Throwable> list = new java.util.ArrayList<>();
    for (Throwable t = e; t != null && list.size() < MAX_CAUSES && seen.add(t); t = t.getCause()) {
      list.add(t);
    }
    return list;
  }
}
