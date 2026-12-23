package com.naneozim.member.application;

/** 서버에서 항목별로 AI를 켜 두었는지. recommendation이 구현한다(ADR 0007: member는 recommendation을 모른다). */
public interface AiAvailability {
  boolean text();

  boolean photo();
}
