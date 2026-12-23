package com.naneozim.member.application;

/** 계정이 짐 이름의 AI 전송을 거절했다. 이미 받은 결과를 지우는 쪽이 듣는다(의존 방향 때문에 직접 부르지 않는다, ADR 0007). */
public record TextSharingDeclined(long userId) {}
