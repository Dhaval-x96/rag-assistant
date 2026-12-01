package com.codebase.assistant.security;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Counts hits per key in fixed time windows (for example "this minute" or "today, UTC").
 * In memory only: counts reset when the app restarts and are not shared between instances.
 */
final class FixedWindowCounter {

    private record Window(long start, int count) {
    }

    private final int limit;
    private final long windowMillis;
    private final Clock clock;
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

    FixedWindowCounter(int limit, Duration window, Clock clock) {
        this.limit = limit;
        this.windowMillis = window.toMillis();
        this.clock = clock;
    }

    /** Records one hit for {@code key}; returns false once the limit for this window is passed. */
    boolean tryAcquire(String key) {
        long start = currentWindowStart();
        Window window = windows.compute(key, (k, old) ->
                old == null || old.start() != start
                        ? new Window(start, 1)
                        : new Window(start, Math.min(old.count() + 1, limit + 1)));
        return window.count() <= limit;
    }

    /** Seconds until the current window ends, for the Retry-After header. At least 1. */
    long secondsUntilReset() {
        long remainingMillis = windowMillis - Math.floorMod(clock.millis(), windowMillis);
        return Math.max(1, (remainingMillis + 999) / 1000);
    }

    private long currentWindowStart() {
        long now = clock.millis();
        return now - Math.floorMod(now, windowMillis);
    }
}
