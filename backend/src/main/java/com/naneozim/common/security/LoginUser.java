package com.naneozim.common.security;

import java.io.Serializable;

/**
 * 세션에 담는 로그인한 사용자. 컨트롤러에서 {@code @AuthenticationPrincipal LoginUser}로 받는다. 로그인을 만드는 auth와 이를 쓰는 모든
 * 패키지가 보므로 common에 둔다(auth는 member만 본다, ADR 0007).
 */
public record LoginUser(long userId) implements Serializable {}
