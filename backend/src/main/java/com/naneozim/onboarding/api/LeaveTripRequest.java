package com.naneozim.onboarding.api;

import com.fasterxml.jackson.annotation.JsonProperty;

/** openapi LeaveTripRequest. nextHostMemberId는 null을 보낼 수 있지만 빼면 400이다. */
record LeaveTripRequest(@JsonProperty(required = true) Long nextHostMemberId) {}
