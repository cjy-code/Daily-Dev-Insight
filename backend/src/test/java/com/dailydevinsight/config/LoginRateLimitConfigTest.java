package com.dailydevinsight.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.validation.BindValidationException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 요청 한도 설정의 등록 조건과 값 검증. 설계: docs/02-design/features/login-rate-limit.md §2.5, T8·T13
 */
class LoginRateLimitConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(LoginRateLimitConfig.class);

    @Test
    @DisplayName("기본값: 켜져 있고 로그인 5회·데모 10회, 필터가 -110 순서로 등록된다")
    void defaultsRegisterFilter() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            LoginRateLimitProperties properties = context.getBean(LoginRateLimitProperties.class);
            assertThat(properties.loginPerMinute()).isEqualTo(5);
            assertThat(properties.demoLoginPerMinute()).isEqualTo(10);
            assertThat(context.getBean(FilterRegistrationBean.class).getOrder()).isEqualTo(-110);
        });
    }

    @Test
    @DisplayName("T8: rate-limit.enabled=false면 필터를 등록하지 않는다")
    void disabledRegistersNothing() {
        runner.withPropertyValues("rate-limit.enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(FilterRegistrationBean.class);
                    assertThat(context).doesNotHaveBean(LoginRateLimiter.class);
                });
    }

    @Test
    @DisplayName("T13: 한도를 0 이하로 설정하면 기동에 실패한다")
    void zeroLimitFailsStartup() {
        runner.withPropertyValues("rate-limit.login-per-minute=0")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause().isInstanceOf(BindValidationException.class));
    }
}
