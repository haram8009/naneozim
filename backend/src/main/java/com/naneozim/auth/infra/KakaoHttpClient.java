package com.naneozim.auth.infra;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.net.URI;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

/** 카카오 REST API로 로그인한다(인가 코드 → 토큰 → 사용자 ID). */
@Component
@EnableConfigurationProperties(KakaoProperties.class)
class KakaoHttpClient implements KakaoClient {

  private static final String AUTHORIZE_URL = "https://kauth.kakao.com/oauth/authorize";
  private static final String TOKEN_URL = "https://kauth.kakao.com/oauth/token";
  private static final String USER_URL = "https://kapi.kakao.com/v2/user/me";

  private final KakaoProperties properties;
  private final RestClient http;

  KakaoHttpClient(KakaoProperties properties, RestClient.Builder builder) {
    this.properties = properties;
    this.http = builder.build();
  }

  @Override
  public URI authorizeUri(String state) {
    return UriComponentsBuilder.fromUriString(AUTHORIZE_URL)
        .queryParam("response_type", "code")
        .queryParam("client_id", properties.clientId())
        .queryParam("redirect_uri", properties.redirectUri())
        .queryParam("state", state)
        .encode()
        .build()
        .toUri();
  }

  @Override
  public long fetchUserId(String code) {
    try {
      Token token =
          http.post()
              .uri(TOKEN_URL)
              .contentType(MediaType.APPLICATION_FORM_URLENCODED)
              .body(tokenRequest(code))
              .retrieve()
              .body(Token.class);
      if (token == null || token.accessToken() == null) {
        throw new KakaoLoginException("카카오 토큰 응답에 access_token이 없다", null);
      }
      KakaoUser user =
          http.get()
              .uri(USER_URL)
              .header("Authorization", "Bearer " + token.accessToken())
              .retrieve()
              .body(KakaoUser.class);
      if (user == null || user.id() == null) {
        throw new KakaoLoginException("카카오 사용자 응답에 id가 없다", null);
      }
      return user.id();
    } catch (RestClientException e) {
      throw new KakaoLoginException("카카오 호출 실패", e);
    }
  }

  private MultiValueMap<String, String> tokenRequest(String code) {
    MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
    form.add("grant_type", "authorization_code");
    form.add("client_id", properties.clientId());
    form.add("redirect_uri", properties.redirectUri());
    form.add("code", code);
    if (StringUtils.hasText(properties.clientSecret())) {
      form.add("client_secret", properties.clientSecret());
    }
    return form;
  }

  record Token(@JsonProperty("access_token") String accessToken) {}

  record KakaoUser(Long id) {}
}
