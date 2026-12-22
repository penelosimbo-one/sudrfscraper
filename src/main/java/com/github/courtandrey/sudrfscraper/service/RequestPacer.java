package com.github.courtandrey.sudrfscraper.service;

import com.github.courtandrey.sudrfscraper.configuration.ApplicationConfiguration;
import com.github.courtandrey.sudrfscraper.service.logger.LoggingLevel;
import com.github.courtandrey.sudrfscraper.service.logger.SimpleLogger;

/**
 * One request rate for the whole application.
 * <p>
 * The pause is shared by all threads and all courts, not kept per court: the courts sit behind
 * one front server, which counts requests by our address, so polite treatment of each single
 * court does not help. For the same reason a refusal received by one thread stops all of them.
 * <p>
 * The interval is between request starts. A slow answer therefore does not lower the rate as
 * long as another thread is free to send the next request.
 */
public class RequestPacer {
    public static final long DEFAULT_INTERVAL_MS = 2_000;
    public static final long DEFAULT_REFUSAL_PAUSE_MS = 60_000;
    public static final int DEFAULT_THREADS = 8;
    private static final long MAX_REFUSAL_PAUSE_FACTOR = 16;

    private static RequestPacer instance;

    private final long intervalMs;
    private final long refusalPauseMs;
    private long nextStart = 0;
    private long lastRefusal = Long.MIN_VALUE;
    private long factor = 1;

    public RequestPacer(long intervalMs, long refusalPauseMs) {
        this.intervalMs = intervalMs;
        this.refusalPauseMs = refusalPauseMs;
    }

    public static synchronized RequestPacer getInstance() {
        if (instance == null) {
            instance = new RequestPacer(
                    property("dev.request.interval_ms", DEFAULT_INTERVAL_MS),
                    property("dev.request.refusal_pause_ms", DEFAULT_REFUSAL_PAUSE_MS));
        }
        return instance;
    }

    /** How many courts are read at once. Courts take 10-20 s to answer, so two are not enough. */
    public static int threads() {
        return (int) Math.max(1, property("dev.request.threads", DEFAULT_THREADS));
    }

    private static long property(String key, long byDefault) {
        String value = ApplicationConfiguration.getInstance().getProperty(key);
        if (value == null || value.isBlank()) return byDefault;
        long parsed = Long.parseLong(value.trim());
        if (parsed < 0) throw new IllegalArgumentException(key + " must not be negative");
        return parsed;
    }

    /**
     * Waits for this request's turn and returns the moment it may start (for {@link #refused}).
     * The loop re-checks after waking: a refusal may have moved the queue while we slept.
     */
    public synchronized long acquire() throws InterruptedException {
        long now = now();
        while (now < nextStart) {
            wait(nextStart - now);
            now = now();
        }
        nextStart = now + intervalMs;
        return now;
    }

    /** The server refused a request started at {@code startedAt}: everybody waits, longer each time. */
    public synchronized void refused(long startedAt, String reason) {
        // Requests already in flight when the first refusal came are the same refusal, not a new one.
        if (startedAt <= lastRefusal) return;
        lastRefusal = now();
        long pause = refusalPauseMs * factor;
        nextStart = Math.max(nextStart, lastRefusal + pause);
        factor = Math.min(factor * 2, MAX_REFUSAL_PAUSE_FACTOR);
        SimpleLogger.log(LoggingLevel.WARNING,
                "Server refuses requests (" + reason + "). All requests are paused for " + pause / 1000 + " s");
    }

    public synchronized void accepted(long startedAt) {
        if (startedAt > lastRefusal) factor = 1;
    }

    private static long now() {
        return System.nanoTime() / 1_000_000;
    }
}
