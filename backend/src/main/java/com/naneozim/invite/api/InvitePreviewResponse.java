package com.naneozim.invite.api;

import java.time.LocalDate;

/** 미리보기. 멤버 이름·인원·금액·짐은 담지 않는다(NT07). joinedTripId는 키를 빼지 않고 null로 보낸다. */
public record InvitePreviewResponse(
    String destination,
    Integer coverId,
    LocalDate startDate,
    LocalDate endDate,
    boolean full,
    String joinedTripId) {}
