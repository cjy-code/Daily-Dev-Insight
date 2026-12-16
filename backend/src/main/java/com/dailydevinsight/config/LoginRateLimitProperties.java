package com.dailydevinsight.config;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * 로그인·데모 입장 POST의 IP별 1분 요청 한도 설정입니다.
 * 설계: docs/02-design/features/login-rate-limit.md §2.5
 *
 * @param enabled            false면 필터를 등록하지 않는다
 * @param loginPerMinute     POST /login, /admin/login 합산 한도
 * @param demoLoginPerMinute POST /auth/demo-login 한도
 */
@Validated
@ConfigurationProperties(prefix = "rate-limit")
public record LoginRateLimitProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("5") @Min(1) int loginPerMinute,
        @DefaultValue("10") @Min(1) int demoLoginPerMinute
) {
}
