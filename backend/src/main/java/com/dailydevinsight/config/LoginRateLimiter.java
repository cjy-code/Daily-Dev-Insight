package com.dailydevinsight.config;

import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * IP·그룹별 1분 고정 창 요청 카운터입니다. 서버 1대 기준이라 메모리에만 둡니다.
 * 설계: docs/02-design/features/login-rate-limit.md §2.2
 */
public class LoginRateLimiter {

    static final long WINDOW_MILLIS = 60_000L;
    static final int DEFAULT_SOFT_CAP = 100_000;

    private final Clock clock;
    private final int softCap;
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final AtomicLong lastCleanupMillis;

    /**
     * @date 2026-12-16
     * @desc 기본 크기 상한(100,000키)으로 카운터를 만듭니다.
     */
    public LoginRateLimiter(Clock clock) {
        this(clock, DEFAULT_SOFT_CAP);
    }

    /**
     * @date 2026-12-16
     * @desc 크기 상한을 지정해 카운터를 만듭니다(테스트용).
     */
    LoginRateLimiter(Clock clock, int softCap) {
        this.clock = clock;
        this.softCap = softCap;
        this.lastCleanupMillis = new AtomicLong(clock.millis());
    }

    /**
     * @date 2026-12-16
     * @desc 요청 1회를 기록하고 한도 안이면 허용합니다. 크기 상한 이상에서 처음 보는 키는 기록하지 않고 허용합니다(fail-open).
     */
    public Decision tryAcquire(String group, String clientIp, int limitPerWindow) {
        long now = clock.millis();
        maybeCleanup(now);

        String key = group + ":" + clientIp;
        if (!windows.containsKey(key) && windows.size() >= softCap) {
            return Decision.untracked();
        }

        AtomicBoolean firstRejection = new AtomicBoolean(false);
        Window window = windows.compute(key, (k, current) -> {
            if (current == null || now - current.startMillis >= WINDOW_MILLIS) {
                return new Window(now, 1, false);
            }
            int count = current.count + 1;
            boolean rejected = count > limitPerWindow;
            if (rejected && !current.rejectionLogged) {
                firstRejection.set(true);
            }
            return new Window(current.startMillis, count, current.rejectionLogged || rejected);
        });

        if (window.count <= limitPerWindow) {
            return Decision.allowed(window.count);
        }
        long remainingMillis = Math.max(0L, window.startMillis + WINDOW_MILLIS - now);
        long retryAfterSeconds = Math.max(1L, (remainingMillis + 999L) / 1000L);
        return Decision.rejected(window.count, retryAfterSeconds, firstRejection.get());
    }

    /**
     * @date 2026-12-16
     * @desc 만료된 창 정리를 1분에 최대 한 번, 선점한 요청 하나만 수행합니다(요청마다 전체 순회 방지).
     */
    private void maybeCleanup(long now) {
        long last = lastCleanupMillis.get();
        if (now - last < WINDOW_MILLIS || !lastCleanupMillis.compareAndSet(last, now)) {
            return;
        }
        windows.entrySet().removeIf(entry -> now - entry.getValue().startMillis >= WINDOW_MILLIS);
    }

    /**
     * @date 2026-12-16
     * @desc 현재 추적 중인 키 수를 돌려줍니다(테스트용).
     */
    int trackedKeyCount() {
        return windows.size();
    }

    /**
     * @date 2026-12-16
     * @desc 추적 키 수가 크기 상한에 도달했는지 돌려줍니다(테스트용).
     */
    boolean isSoftCapReached() {
        return windows.size() >= softCap;
    }

    private record Window(long startMillis, int count, boolean rejectionLogged) {
    }

    /**
     * 판정 결과. {@code firstRejectionInWindow}는 같은 키·같은 창에서 처음 거절된 요청에만 참입니다(로그 1회용).
     */
    public record Decision(boolean allowed, boolean tracked, int count, long retryAfterSeconds, boolean firstRejectionInWindow) {

        /**
         * @date 2026-12-16
         * @desc 한도 안이라 허용된 요청의 판정을 만듭니다.
         */
        static Decision allowed(int count) {
            return new Decision(true, true, count, 0L, false);
        }

        /**
         * @date 2026-12-16
         * @desc 크기 상한 때문에 기록하지 않고 통과시킨 요청의 판정을 만듭니다.
         */
        static Decision untracked() {
            return new Decision(true, false, 0, 0L, false);
        }

        /**
         * @date 2026-12-16
         * @desc 한도를 넘어 거절된 요청의 판정을 만듭니다.
         */
        static Decision rejected(int count, long retryAfterSeconds, boolean firstRejectionInWindow) {
            return new Decision(false, true, count, retryAfterSeconds, firstRejectionInWindow);
        }
    }
}
