package com.naneozim.auth.infra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.naneozim.common.security.LoginUser;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class KakaoEmailTest {
  private KakaoClient.Profile login(String user) {
    var builder = RestClient.builder();
    var server = MockRestServiceServer.bindTo(builder).build();
    server
        .expect(requestTo("https://kauth.kakao.com/oauth/token"))
        .andRespond(withSuccess("{\"access_token\":\"test\"}", MediaType.APPLICATION_JSON));
    server
        .expect(requestTo("https://kapi.kakao.com/v2/user/me"))
        .andRespond(withSuccess(user, MediaType.APPLICATION_JSON));
    return new KakaoHttpClient(new KakaoProperties("test", "", "/", ""), builder)
        .fetchProfile("code");
  }

  @Test
  void 제공한_이메일은_세션_식별값에_섞이지_않는다() {
    String user =
        """
        {"id":42,"kakao_account":{"email_needs_agreement":false,"email":"me@example.com"}}
        """;
    var profile = login(user);
    assertThat(profile.email()).isEqualTo("me@example.com");
    assertThat(new LoginUser(7, profile.email()).toString()).isEqualTo("LoginUser[userId=7]");
  }

  @Test
  void 이메일이_없거나_동의가_필요해도_로그인한다() {
    assertThat(login("{\"id\":42}")).isEqualTo(new KakaoClient.Profile(42, null));
    String user =
        """
        {"id":42,"kakao_account":{"email_needs_agreement":true,"email":"me@example.com"}}
        """;
    assertThat(login(user).email()).isNull();
  }
}
