package com.naneozim.auth.application;

import java.io.Serializable;

/** 세션에 담는 로그인한 사용자. 컨트롤러에서 {@code @AuthenticationPrincipal LoginUser}로 받는다. */
public record LoginUser(long userId) implements Serializable {}
