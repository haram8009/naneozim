package com.naneozim.auth.api;

import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 카카오로 보낸 뒤 아직 돌아오지 않은 로그인들. state마다 돌아갈 주소를 둔다. 같은 브라우저에서 초대 링크를 두 탭에서 열어 로그인을 두 번 시작해도 먼저 시작한 쪽을
 * 마칠 수 있게 한다. 세션에 담기므로 최근 몇 개만 둔다.
 */
final class PendingLogins implements Serializable {

  private static final int MAX = 5;

  private final LinkedHashMap<String, String> redirectByState = new LinkedHashMap<>();

  void add(String state, String redirect) {
    redirectByState.put(state, redirect);
    while (redirectByState.size() > MAX) {
      Iterator<String> oldest = redirectByState.keySet().iterator();
      oldest.next();
      oldest.remove();
    }
  }

  /** 그 state의 돌아갈 주소를 꺼내고 지운다. 없으면 null. 비교는 상수 시간으로 한다. */
  String take(String state) {
    if (state == null) {
      return null;
    }
    byte[] received = state.getBytes(StandardCharsets.UTF_8);
    for (Map.Entry<String, String> entry : redirectByState.entrySet()) {
      if (MessageDigest.isEqual(entry.getKey().getBytes(StandardCharsets.UTF_8), received)) {
        redirectByState.remove(entry.getKey());
        return entry.getValue();
      }
    }
    return null;
  }
}
