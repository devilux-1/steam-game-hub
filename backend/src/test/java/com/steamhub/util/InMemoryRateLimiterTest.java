package com.steamhub.util;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 进程内滑动窗口限流器单元测试：验证放行次数、窗口滑动、来源隔离与参数校验。
 */
class InMemoryRateLimiterTest {

    @Test
    void allowsUpToLimitAndRejectsNextWithinWindow() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        InMemoryRateLimiter limiter = new InMemoryRateLimiter(10, 60_000L, clock);

        for (int i = 0; i < 10; i++) {
            assertThat(limiter.tryAcquire("10.0.0.1")).as("第 %d 次应放行", i + 1).isTrue();
        }
        assertThat(limiter.tryAcquire("10.0.0.1")).isFalse();
    }

    @Test
    void allowsAgainAfterWindowExpires() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        InMemoryRateLimiter limiter = new InMemoryRateLimiter(2, 60_000L, clock);
        assertThat(limiter.tryAcquire("a")).isTrue();
        clock.advance(Duration.ofSeconds(30));
        assertThat(limiter.tryAcquire("a")).isTrue();
        assertThat(limiter.tryAcquire("a")).isFalse();

        // 第一条记录在 60 秒后过期，但第二条仍需等到它自己的 60 秒窗口结束
        clock.advance(Duration.ofSeconds(30));
        assertThat(limiter.tryAcquire("a")).isTrue();
        assertThat(limiter.tryAcquire("a")).isFalse();
        clock.advance(Duration.ofSeconds(30));
        assertThat(limiter.tryAcquire("a")).isTrue();
    }

    @Test
    void tracksDifferentSourcesIndependentlyAndMergesBlankKeys() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        InMemoryRateLimiter limiter = new InMemoryRateLimiter(1, 60_000L, clock);

        assertThat(limiter.tryAcquire("a")).isTrue();
        assertThat(limiter.tryAcquire("b")).isTrue();
        assertThat(limiter.tryAcquire("a")).isFalse();
        assertThat(limiter.tryAcquire("b")).isFalse();
        assertThat(limiter.tryAcquire(null)).isTrue();
        assertThat(limiter.tryAcquire("")).isFalse();
        assertThat(limiter.tryAcquire("   ")).isFalse();
    }

    @Test
    void rejectsNonPositiveConstructorArguments() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        assertThatThrownBy(() -> new InMemoryRateLimiter(0, 60_000L, clock))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InMemoryRateLimiter(1, 0L, clock))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InMemoryRateLimiter(1, 60_000L, null))
                .isInstanceOf(NullPointerException.class);
    }

    /**
     * 可手动推进的测试时钟，避免单测等待真实时间。
     */
    private static final class MutableClock extends Clock {

        /** 当前时刻 */
        private Instant instant;

        /**
         * 使用固定 UTC 时区创建时钟。
         *
         * @param instant 初始时刻，非空
         */
        private MutableClock(Instant instant) {
            this.instant = instant;
        }

        /**
         * 将时钟向前推进指定时长。
         *
         * @param duration 推进时长，非负
         */
        private void advance(Duration duration) {
            instant = instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
