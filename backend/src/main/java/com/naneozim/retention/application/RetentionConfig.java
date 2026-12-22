package com.naneozim.retention.application;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** 보관 기간 정리({@link RetentionCleanup})를 정해진 시각에 돌린다. */
@Configuration
@EnableScheduling
class RetentionConfig {}
