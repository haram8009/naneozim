package com.naneozim.auth.infra;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.naneozim.common.error.SafeThrowable;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

/** 카카오 REST API로 로그인하고(인가 코드 → 토큰 → 사용자 ID) 탈퇴할 때 연결을 끊는다. */
@Component
@EnableConfigurationProperties(KakaoProperties.class)
class KakaoHttpClient implements KakaoClient {

  private static final String AUTHORIZE_URL = "https://kauth.kakao.com/oauth/authorize";
  private static final String TOKEN_URL = "https://kauth.kakao.com/oauth/token";
  private static final String USER_URL = "https://kapi.kakao.com/v2/user/me";

  private static final String UNLINK_URL = "https://kapi.kakao.com/v1/user/unlink";
  private static final Duration UNLINK_TIMEOUT = Duration.ofSeconds(5);
  // 끊을 연결이 없다는 응답(카카오 '에러 코드' 문서). 연결만 끊기고 탈퇴가 실패한 뒤 다시 시도하면 -101이 온다
  private static final Set<Integer> NOTHING_TO_UNLINK = Set.of(-101, -103);

  private static final Logger log = LoggerFactory.getLogger(KakaoHttpClient.class);

  private final KakaoProperties properties;
  private final RestClient http;
  private final RestClient unlinkHttp;
  private final String unlinkUrl;

  @Autowired
  KakaoHttpClient(KakaoProperties properties, RestClient.Builder builder) {
    this(properties, builder, UNLINK_URL, UNLINK_TIMEOUT);
  }

  KakaoHttpClient(
      KakaoProperties properties,
      RestClient.Builder builder,
      String unlinkUrl,
      Duration unlinkTimeout) {
    this.properties = properties;
    this.http = builder.build();
    this.unlinkHttp = builder.clone().requestFactory(requestFactory(unlinkTimeout)).build();
    this.unlinkUrl = unlinkUrl;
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
  public Profile fetchProfile(String code) {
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
      return new Profile(user.id(), user.account() == null ? null : user.account().providedEmail());
    } catch (RestClientException e) {
      throw new KakaoLoginException("카카오 호출 실패", e);
    }
  }

  @Override
  public void unlink(long kakaoUserId) {
    if (!StringUtils.hasText(properties.adminKey())) {
      throw unlinkFailed("KAKAO_ADMIN_KEY가 비어 있다");
    }
    KakaoUser unlinked;
    try {
      unlinked =
          unlinkHttp
              .post()
              .uri(unlinkUrl)
              .header("Authorization", "KakaoAK " + properties.adminKey())
              .contentType(MediaType.APPLICATION_FORM_URLENCODED)
              .body(unlinkRequest(kakaoUserId))
              .retrieve()
              .body(KakaoUser.class);
    } catch (RestClientResponseException e) {
      int status = e.getStatusCode().value();
      Integer code = errorCode(e);
      if (status == 400 && code != null && NOTHING_TO_UNLINK.contains(code)) {
        return;
      }
      throw unlinkFailed("status=" + status + " code=" + code);
    } catch (RuntimeException e) {
      // 시간 초과·연결 실패·깨진 응답. 헤더에 쓸 수 없는 키면 메시지에 키가 실리므로 종류만 남긴다
      throw unlinkFailed(SafeThrowable.types(e));
    }
    if (unlinked == null || unlinked.id() == null || unlinked.id() != kakaoUserId) {
      throw unlinkFailed("응답의 id가 요청과 다르다");
    }
  }

  private static KakaoUnlinkException unlinkFailed(String reason) {
    log.warn("카카오 연결 해제 실패: {}", reason);
    return new KakaoUnlinkException("카카오 연결 해제 실패: " + reason);
  }

  private static Integer errorCode(RestClientResponseException e) {
    try {
      KakaoError error = e.getResponseBodyAs(KakaoError.class);
      return error == null ? null : error.code();
    } catch (RuntimeException unreadable) {
      return null;
    }
  }

  private static MultiValueMap<String, String> unlinkRequest(long kakaoUserId) {
    MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
    form.add("target_id_type", "user_id");
    form.add("target_id", String.valueOf(kakaoUserId));
    return form;
  }

  private static JdkClientHttpRequestFactory requestFactory(Duration timeout) {
    JdkClientHttpRequestFactory factory =
        new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(timeout).build());
    factory.setReadTimeout(timeout);
    return factory;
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

  record KakaoUser(Long id, @JsonProperty("kakao_account") KakaoAccount account) {}

  record KakaoAccount(@JsonProperty("email_needs_agreement") Boolean needsAgreement, String email) {
    String providedEmail() {
      if (!Boolean.FALSE.equals(needsAgreement) || !StringUtils.hasText(email)) {
        return null;
      }
      return email.strip();
    }
  }

  record KakaoError(Integer code) {}
}
