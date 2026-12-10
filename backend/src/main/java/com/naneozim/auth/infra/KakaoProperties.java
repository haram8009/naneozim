package com.naneozim.auth.infra;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 카카오 앱 설정. 환경 변수 KAKAO_CLIENT_ID, KAKAO_CLIENT_SECRET, KAKAO_REDIRECT_URI로 준다. */
@ConfigurationProperties("kakao")
public record KakaoProperties(String clientId, String clientSecret, String redirectUri) {}
