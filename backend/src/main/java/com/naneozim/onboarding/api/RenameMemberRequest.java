package com.naneozim.onboarding.api;

import jakarta.validation.constraints.NotNull;

/** openapi RenameMemberRequest. 길이는 앞뒤 공백을 지운 뒤 서비스가 본다. */
record RenameMemberRequest(@NotNull String name) {}
