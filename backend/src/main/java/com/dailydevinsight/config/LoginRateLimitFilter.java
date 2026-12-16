package com.dailydevinsight.config;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 로그인·데모 입장 POST를 IP별 1분 한도로 거릅니다. 보안 필터 체인(인증·CSRF·세션 생성)보다 먼저 실행됩니다.
 * IP는 {@code request.getRemoteAddr()}만 씁니다. 운영에서는 Caddy가 전달 헤더를 정리하고
 * ForwardedHeaderFilter가 실제 방문자 IP로 바꿔 둔 값입니다.
 * 설계: docs/02-design/features/login-rate-limit.md §2.3~2.6
 */
@Slf4j
public class LoginRateLimitFilter extends OncePerRequestFilter {

    static final String GROUP_LOGIN = "login";
    static final String GROUP_DEMO = "demo";
    static final String MESSAGE = "요청이 너무 많습니다. 잠시 후 다시 시도해 주세요.";
    static final String METRIC_NAME = "login.rate.limit.rejected";
    private static final int MAX_WARN_LOGS_PER_MINUTE = 20;

    /** 대상 경로(정확히 일치) → 그룹 */
    private static final Map<String, String> PATH_GROUPS = Map.of(
            "/login", GROUP_LOGIN,
            "/admin/login", GROUP_LOGIN,
            "/auth/demo-login", GROUP_DEMO
    );

    /** context path를 뺀 앱 내부 경로. 세미콜론 매개변수(;jsessionid 등)는 제거된다. */
    private static final UrlPathHelper PATH_HELPER = new UrlPathHelper();

    private final LoginRateLimiter limiter;
    private final LoginRateLimitProperties properties;
    private final Clock clock;
    private final Counter loginRejectedCounter;
    private final Counter demoRejectedCounter;
    private final AtomicLong warnMinute = new AtomicLong(-1L);
    private final AtomicInteger warnCount = new AtomicInteger();
    private final AtomicLong softCapWarnMinute = new AtomicLong(-1L);

    /**
     * @date 2026-12-16
     * @desc 한도 저장소·설정·시계를 받고, MeterRegistry가 있으면 그룹별 거절 지표를 등록합니다.
     */
    public LoginRateLimitFilter(
            LoginRateLimiter limiter,
            LoginRateLimitProperties properties,
            Clock clock,
            MeterRegistry meterRegistry
    ) {
        this.limiter = limiter;
        this.properties = properties;
        this.clock = clock;
        this.loginRejectedCounter = meterRegistry == null ? null
                : Counter.builder(METRIC_NAME).tag("group", GROUP_LOGIN).register(meterRegistry);
        this.demoRejectedCounter = meterRegistry == null ? null
                : Counter.builder(METRIC_NAME).tag("group", GROUP_DEMO).register(meterRegistry);
    }

    /**
     * @date 2026-12-16
     * @desc POST이면서 대상 경로(로그인·관리자 로그인·데모 입장)와 정확히 일치하는 요청만 거릅니다.
     */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equalsIgnoreCase(request.getMethod()) || !PATH_GROUPS.containsKey(PATH_HELPER.getPathWithinApplication(request));
    }

    /**
     * @date 2026-12-16
     * @desc 그룹별 한도로 요청을 판정해 허용이면 다음 필터로 넘기고, 초과면 지표·로그를 남긴 뒤 429로 응답합니다.
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String path = PATH_HELPER.getPathWithinApplication(request);
        String group = PATH_GROUPS.get(path);
        int limit = GROUP_DEMO.equals(group) ? properties.demoLoginPerMinute() : properties.loginPerMinute();
        String clientIp = request.getRemoteAddr();

        LoginRateLimiter.Decision decision = limiter.tryAcquire(group, clientIp, limit);
        if (!decision.tracked()) {
            warnSoftCapReached();
        }
        if (decision.allowed()) {
            filterChain.doFilter(request, response);
            return;
        }

        countRejection(group);
        if (decision.firstRejectionInWindow() && allowWarnLog()) {
            log.warn("[rate-limit] 요청 한도 초과 group={} ip={} countInWindow={}", group, clientIp, decision.count());
        }
        writeTooManyRequests(request, response, path, decision.retryAfterSeconds());
    }

    /**
     * @date 2026-12-16
     * @desc 429 응답을 씁니다. JSON 요청에는 JSON, 그 외에는 고정된 로그인 화면 링크가 있는 안내 HTML을 씁니다.
     */
    private void writeTooManyRequests(HttpServletRequest request, HttpServletResponse response, String path, long retryAfterSeconds)
            throws IOException {
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds));
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        if (isJsonRequest(request)) {
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write("{\"success\":false,\"errorCode\":\"TOO_MANY_REQUESTS\",\"message\":\"" + MESSAGE + "\"}");
            return;
        }
        String backPath = "/admin/login".equals(path) ? "/admin/login" : "/login";
        response.setContentType(MediaType.TEXT_HTML_VALUE);
        response.getWriter().write("<!DOCTYPE html><html lang=\"ko\"><head><meta charset=\"UTF-8\"><title>잠시 후 다시 시도해 주세요</title></head>"
                + "<body><p>" + MESSAGE + "</p><a href=\"" + request.getContextPath() + backPath + "\">로그인 화면으로 돌아가기</a></body></html>");
    }

    /**
     * @date 2026-12-16
     * @desc 요청 본문이 JSON이거나 응답으로 JSON을 기대하는(Accept) 요청인지 판별합니다.
     */
    private boolean isJsonRequest(HttpServletRequest request) {
        String contentType = request.getContentType();
        if (contentType != null && contentType.startsWith(MediaType.APPLICATION_JSON_VALUE)) {
            return true;
        }
        String accept = request.getHeader(HttpHeaders.ACCEPT);
        return accept != null && accept.contains(MediaType.APPLICATION_JSON_VALUE);
    }

    /**
     * @date 2026-12-16
     * @desc 그룹별 거절 지표를 1 올립니다. MeterRegistry가 없으면 아무것도 하지 않습니다.
     */
    private void countRejection(String group) {
        Counter counter = GROUP_DEMO.equals(group) ? demoRejectedCounter : loginRejectedCounter;
        if (counter != null) {
            counter.increment();
        }
    }

    /**
     * @date 2026-12-16
     * @desc 다수 IP 공격 시 로그 폭주를 막기 위해 거절 WARN을 1분에 최대 20줄로 제한합니다.
     */
    private boolean allowWarnLog() {
        long minute = clock.millis() / LoginRateLimiter.WINDOW_MILLIS;
        long current = warnMinute.get();
        if (current != minute && warnMinute.compareAndSet(current, minute)) {
            warnCount.set(0);
        }
        return warnCount.incrementAndGet() <= MAX_WARN_LOGS_PER_MINUTE;
    }

    /**
     * @date 2026-12-16
     * @desc 추적 키가 상한에 도달해 새 IP를 통과시키고 있음을 1분에 한 번 WARN으로 남깁니다.
     */
    private void warnSoftCapReached() {
        long minute = clock.millis() / LoginRateLimiter.WINDOW_MILLIS;
        long current = softCapWarnMinute.get();
        if (current != minute && softCapWarnMinute.compareAndSet(current, minute)) {
            log.warn("[rate-limit] 추적 키 수가 상한에 도달해 새 IP는 제한 없이 통과시킵니다(fail-open).");
        }
    }
}
