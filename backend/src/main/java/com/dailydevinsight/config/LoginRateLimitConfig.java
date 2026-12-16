package com.dailydevinsight.config;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.security.SecurityProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * 로그인·데모 입장 요청 한도 필터를 등록합니다. 필터 클래스에는 @Component를 붙이지 않아
 * {@code @WebMvcTest} 슬라이스에는 자동으로 들어가지 않습니다(필요한 테스트만 이 설정을 import).
 * 설계: docs/02-design/features/login-rate-limit.md §2.3
 */
@Configuration
@EnableConfigurationProperties(LoginRateLimitProperties.class)
@ConditionalOnProperty(prefix = "rate-limit", name = "enabled", havingValue = "true", matchIfMissing = true)
public class LoginRateLimitConfig {

    /** ForwardedHeaderFilter(최우선) 다음, springSecurityFilterChain(-100) 앞 */
    static final int FILTER_ORDER = SecurityProperties.DEFAULT_FILTER_ORDER - 10;

    /**
     * @date 2026-12-16
     * @desc 앱 전체가 공유하는 IP별 카운터를 만듭니다. Clock 빈이 없으면 시스템 UTC 시계를 씁니다.
     */
    @Bean
    public LoginRateLimiter loginRateLimiter(ObjectProvider<Clock> clockProvider) {
        return new LoginRateLimiter(clockProvider.getIfAvailable(Clock::systemUTC));
    }

    /**
     * @date 2026-12-16
     * @desc 요청 한도 필터를 ForwardedHeaderFilter 다음, 보안 필터 체인(-100) 앞(-110) 순서로 대상 경로에만 등록합니다.
     */
    @Bean
    public FilterRegistrationBean<LoginRateLimitFilter> loginRateLimitFilterRegistration(
            LoginRateLimiter loginRateLimiter,
            LoginRateLimitProperties properties,
            ObjectProvider<Clock> clockProvider,
            ObjectProvider<MeterRegistry> meterRegistryProvider
    ) {
        LoginRateLimitFilter filter = new LoginRateLimitFilter(
                loginRateLimiter,
                properties,
                clockProvider.getIfAvailable(Clock::systemUTC),
                meterRegistryProvider.getIfAvailable()
        );
        FilterRegistrationBean<LoginRateLimitFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setName("loginRateLimitFilter");
        registration.setOrder(FILTER_ORDER);
        registration.addUrlPatterns("/login", "/admin/login", "/auth/demo-login");
        return registration;
    }
}
