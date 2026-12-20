package com.steamhub.util;

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;

/**
 * 进程内滑动窗口限流器：按来源键限制一个时间窗口内的放行次数。
 * 单机部署使用，重启后计数清零；窗口长度同时决定过期记录的清理周期。
 */
public class InMemoryRateLimiter {

    /** 每个窗口内允许的最大次数，必须大于 0 */
    private final int maxRequests;

    /** 窗口长度（毫秒），必须大于 0 */
    private final long windowMillis;

    /** 时间来源，生产传系统时钟，测试可注入可推进的时钟 */
    private final Clock clock;

    /** 来源键到本次窗口内放行时间戳的映射 */
    private final Map<String, Deque<Long>> records = new HashMap<>();

    /** 上次清理过期来源的时间戳（毫秒） */
    private long lastCleanupAt;

    /**
     * 构造限流器。
     *
     * @param maxRequests 每个窗口内的最大放行次数，必须大于 0
     * @param windowMillis 窗口长度毫秒，必须大于 0
     * @param clock 时钟，非空
     */
    public InMemoryRateLimiter(int maxRequests, long windowMillis, Clock clock) {
        if (maxRequests <= 0 || windowMillis <= 0) {
            throw new IllegalArgumentException("maxRequests 与 windowMillis 必须大于 0");
        }
        this.maxRequests = maxRequests;
        this.windowMillis = windowMillis;
        this.clock = Objects.requireNonNull(clock, "clock 不能为空");
        this.lastCleanupAt = clock.millis();
    }

    /**
     * 尝试为指定来源占用一次配额。
     * 请求参数：key —— 来源标识（如客户端 IP），非空；空串按 unknown 处理
     * 返回参数：放行返回 true；当前窗口内次数已满返回 false，本次不计入
     */
    public synchronized boolean tryAcquire(String key) {
        long now = clock.millis();
        String source = key == null || key.isBlank() ? "unknown" : key;
        if (now - lastCleanupAt >= windowMillis) {
            cleanup(now);
            lastCleanupAt = now;
        }
        Deque<Long> attempts = records.computeIfAbsent(source, ignored -> new ArrayDeque<>());
        while (!attempts.isEmpty() && now - attempts.peekFirst() >= windowMillis) {
            attempts.removeFirst();
        }
        if (attempts.size() >= maxRequests) {
            return false;
        }
        attempts.addLast(now);
        return true;
    }

    /**
     * 清理已没有任何窗口内记录或最新记录已过期的来源，避免长期运行累积。
     * 请求参数：now —— 当前时间毫秒
     * 返回参数：无
     */
    private void cleanup(long now) {
        Iterator<Map.Entry<String, Deque<Long>>> iterator = records.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, Deque<Long>> entry = iterator.next();
            Deque<Long> attempts = entry.getValue();
            while (!attempts.isEmpty() && now - attempts.peekFirst() >= windowMillis) {
                attempts.removeFirst();
            }
            if (attempts.isEmpty()) {
                iterator.remove();
            }
        }
    }
}
