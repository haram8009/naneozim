package com.naneozim.item.application;

/** 다른 멤버의 요청으로 이 멤버가 챙기는 짐이 달라졌을 수 있다. 부른 쪽은 이 멤버 행을 이미 쓰기 잠금으로 잡고 있어야 한다. */
public record BagChanged(long tripId, long memberId) {}
