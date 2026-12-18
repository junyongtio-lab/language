package com.linguavoice.ai;

import java.util.Locale;
import java.util.function.LongPredicate;
import java.util.function.LongSupplier;

/** A single installation's allowance. Only resumed activities run the clock. */
final class TrialTimer {
    static final long LIMIT_MS = 8 * 60_000L;
    // Reserve a short interval before use so killing the process cannot refund time.
    private static final long RESERVE_MS = 5_000L;

    private final LongSupplier clock;
    private final LongPredicate save;
    private long remaining, saved, lastTick;
    private boolean running, storageError;

    TrialTimer(long balance, LongSupplier clock, LongPredicate save) {
        this.clock = clock;
        this.save = save;
        storageError = balance < 0 || balance > LIMIT_MS;
        remaining = saved = storageError ? 0 : balance;
    }

    void resume() {
        // Leave setup untimed until this installation's first turn.
        if (remaining < LIMIT_MS) start();
    }

    void start() {
        if (!running && remaining > 0) {
            running = true;
            lastTick = clock.getAsLong();
            reserve();
        }
    }

    long remainingMs() {
        if (running) {
            update();
            reserve();
        }
        return remaining;
    }

    void pause() {
        if (!running) return;
        update();
        running = false;
        // Refund unused reserved time on normal backgrounding. Preserve a started
        // trial even when start and pause occur in the same millisecond.
        remaining = Math.min(remaining, LIMIT_MS - 1);
        persist(remaining);
    }

    boolean running() { return running; }
    boolean storageError() { return storageError; }

    private void update() {
        long now = clock.getAsLong();
        remaining = Math.max(0, remaining - Math.max(0, now - lastTick));
        lastTick = Math.max(lastTick, now);
        if (remaining == 0) running = false;
    }

    private void reserve() {
        // Renew one UI tick early so a slightly late repaint cannot expose
        // unreserved time to a process kill between ticks.
        if (saved > 0 && remaining <= saved + 1_000) {
            persist(Math.max(0, remaining - RESERVE_MS));
        }
    }

    private void persist(long value) {
        if (value == saved) return;
        if (save.test(value)) {
            saved = value;
        } else {
            storageError = true;
            running = false;
            remaining = 0;
        }
    }

    static String display(long ms) {
        long seconds = (ms + 999) / 1000;
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }
}
