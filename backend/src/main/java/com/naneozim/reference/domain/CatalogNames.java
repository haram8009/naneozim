package com.naneozim.reference.domain;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** 짐 이름을 품목과 맞출 때 쓰는 정규화(log 12/10 품목 이름 정규화). catalog_alias.alias는 이 모양으로 저장한다. */
public final class CatalogNames {

  private static final Pattern SPACES = Pattern.compile("[\\s\\p{Z}]+");

  private CatalogNames() {}

  /** NFC로 맞추고, 공백을 모두 지우고, 영문을 소문자로 바꾼다. "보조 배터리"와 "보조배터리"는 같다. */
  public static String normalize(String name) {
    String composed = Normalizer.normalize(name, Normalizer.Form.NFC);
    return SPACES.matcher(composed).replaceAll("").toLowerCase(Locale.ROOT);
  }
}
