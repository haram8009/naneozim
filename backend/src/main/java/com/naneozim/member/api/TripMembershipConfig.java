package com.naneozim.member.api;

import com.naneozim.member.application.Membership;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** 여행방 경로 전체에 멤버 확인을 건다(#304). {@code /**}는 하위 경로가 없는 {@code /trips/{tripId}}도 포함한다. */
@Configuration
class TripMembershipConfig implements WebMvcConfigurer {

  private final Membership membership;

  TripMembershipConfig(Membership membership) {
    this.membership = membership;
  }

  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    registry
        .addInterceptor(new TripMembershipInterceptor(membership))
        .addPathPatterns("/trips/{tripId}/**");
  }
}
