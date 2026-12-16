package com.dailydevinsight.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * IP·그룹별 1분 고정 창 카운터 단위 테스트. 설계: docs/02-design/features/login-rate-limit.md §2.2, T5·T9·T9b·T15
 */
class LoginRateLimiterTest {

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-16T00:00:00Z"));

    @Test
    @DisplayName("한도까지는 허용하고 넘으면 거절하며, 같은 창의 첫 거절에만 로그 표시를 한다")
    void allowsUpToLimitThenRejects() {
        LoginRateLimiter limiter = new LoginRateLimiter(clock);

        for (int i = 1; i <= 5; i++) {
            assertThat(limiter.tryAcquire("login", "1.1.1.1", 5).allowed()).isTrue();
        }
        LoginRateLimiter.Decision sixth = limiter.tryAcquire("login", "1.1.1.1", 5);
        LoginRateLimiter.Decision seventh = limiter.tryAcquire("login", "1.1.1.1", 5);

        assertThat(sixth.allowed()).isFalse();
        assertThat(sixth.firstRejectionInWindow()).isTrue();
        assertThat(seventh.allowed()).isFalse();
        assertThat(seventh.firstRejectionInWindow()).isFalse();
    }

    @Test
    @DisplayName("T4: IP와 그룹이 다르면 각자 한도를 쓴다")
    void separateKeysPerIpAndGroup() {
        LoginRateLimiter limiter = new LoginRateLimiter(clock);
        limiter.tryAcquire("login", "1.1.1.1", 1);

        assertThat(limiter.tryAcquire("login", "1.1.1.1", 1).allowed()).isFalse();
        assertThat(limiter.tryAcquire("login", "2.2.2.2", 1).allowed()).isTrue();
        assertThat(limiter.tryAcquire("demo", "1.1.1.1", 1).allowed()).isTrue();
    }

    @Test
    @DisplayName("T5: 창이 지나면(60초) 한도가 초기화된다")
    void windowResetsAfterOneMinute() {
        LoginRateLimiter limiter = new LoginRateLimiter(clock);
        limiter.tryAcquire("login", "1.1.1.1", 1);
        assertThat(limiter.tryAcquire("login", "1.1.1.1", 1).allowed()).isFalse();

        clock.advance(Duration.ofSeconds(60));

        assertThat(limiter.tryAcquire("login", "1.1.1.1", 1).allowed()).isTrue();
    }

    @Test
    @DisplayName("T15: Retry-After는 창 끝까지 남은 초를 올림하고 최소 1초다")
    void retryAfterIsCeiledAndAtLeastOneSecond() {
        LoginRateLimiter limiter = new LoginRateLimiter(clock);
        limiter.tryAcquire("login", "1.1.1.1", 1);

        clock.advance(Duration.ofMillis(10_500));
        assertThat(limiter.tryAcquire("login", "1.1.1.1", 1).retryAfterSeconds()).isEqualTo(50L);

        clock.advance(Duration.ofMillis(49_400));
        assertThat(limiter.tryAcquire("login", "1.1.1.1", 1).retryAfterSeconds()).isEqualTo(1L);
    }

    @Test
    @DisplayName("T9: 만료된 창 정리는 1분이 지난 뒤 한 번만 돌고, 같은 주기 안에서는 다시 돌지 않는다")
    void cleanupRunsAtMostOncePerMinute() {
        LoginRateLimiter limiter = new LoginRateLimiter(clock);
        limiter.tryAcquire("login", "1.1.1.1", 5);            // t=0
        clock.advance(Duration.ofSeconds(30));
        limiter.tryAcquire("login", "2.2.2.2", 5);            // t=30

        clock.advance(Duration.ofSeconds(31));                // t=61: 정리 실행 → 1.1.1.1(61초)만 제거
        limiter.tryAcquire("login", "3.3.3.3", 5);
        assertThat(limiter.trackedKeyCount()).isEqualTo(2);   // 2.2.2.2, 3.3.3.3

        clock.advance(Duration.ofSeconds(39));                // t=100: 2.2.2.2는 만료(70초)지만 직전 정리 후 39초라 정리 안 함
        limiter.tryAcquire("login", "4.4.4.4", 5);
        assertThat(limiter.trackedKeyCount()).isEqualTo(3);

        clock.advance(Duration.ofSeconds(21));                // t=121: 다시 정리 → 2.2.2.2·3.3.3.3 제거
        limiter.tryAcquire("login", "5.5.5.5", 5);
        assertThat(limiter.trackedKeyCount()).isEqualTo(2);   // 4.4.4.4, 5.5.5.5
    }

    @Test
    @DisplayName("T9b: 추적 키가 상한에 도달하면 새 키는 기록하지 않고 통과시키되, 기존 키 제한은 유지한다")
    void softCapLetsNewKeysPassButKeepsExistingLimits() {
        LoginRateLimiter limiter = new LoginRateLimiter(clock, 2);
        limiter.tryAcquire("login", "1.1.1.1", 1);
        limiter.tryAcquire("login", "2.2.2.2", 1);

        LoginRateLimiter.Decision newKey = limiter.tryAcquire("login", "3.3.3.3", 1);
        LoginRateLimiter.Decision newKeyAgain = limiter.tryAcquire("login", "3.3.3.3", 1);

        assertThat(newKey.allowed()).isTrue();
        assertThat(newKey.tracked()).isFalse();
        assertThat(newKeyAgain.allowed()).isTrue();
        assertThat(limiter.trackedKeyCount()).isEqualTo(2);
        assertThat(limiter.isSoftCapReached()).isTrue();
        assertThat(limiter.tryAcquire("login", "1.1.1.1", 1).allowed()).isFalse();
    }

    @Test
    @DisplayName("T17: 여러 스레드가 동시에 새 키를 넣어도 예외 없이 끝나고 추적 키 수는 상한 근처에서 멈춘다")
    void softCapUnderConcurrency() throws Exception {
        LoginRateLimiter limiter = new LoginRateLimiter(clock, 100);
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(8);
        try {
            java.util.List<java.util.concurrent.Future<?>> futures = new java.util.ArrayList<>();
            for (int t = 0; t < 8; t++) {
                int thread = t;
                futures.add(pool.submit(() -> {
                    for (int i = 0; i < 500; i++) {
                        assertThat(limiter.tryAcquire("login", thread + "." + i, 5).allowed()).isTrue();
                    }
                }));
            }
            for (java.util.concurrent.Future<?> future : futures) {
                future.get(10, java.util.concurrent.TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        // soft cap: 동시 삽입으로 상한을 스레드 수만큼 넘을 수 있지만 그 이상 늘지 않는다
        assertThat(limiter.trackedKeyCount()).isBetween(100, 108);
    }
}
