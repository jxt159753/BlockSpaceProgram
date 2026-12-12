package io.github.jxt159753.blockspaceprogram.orbit;

import java.util.function.BooleanSupplier;

final class RemoteReturnAttempt {
    private static final int RETRY_TICKS = 5;
    private static final int NOTICE_DELAY_TICKS = 20;

    private final int startedAt;
    private int retryAt;
    private boolean completed;
    private boolean notified;

    RemoteReturnAttempt(int tick) {
        startedAt = tick;
        retryAt = tick;
    }

    boolean tryReturn(int tick, boolean canTravel, BooleanSupplier detach, BooleanSupplier move) {
        if (completed || !canTravel || tick - retryAt < 0) {
            return false;
        }
        retryAt = tick + RETRY_TICKS;
        completed = detach.getAsBoolean() && move.getAsBoolean();
        return completed;
    }

    void retryNow(int tick) {
        retryAt = tick;
    }

    boolean noticeDue(int tick) {
        if (completed || notified || tick - startedAt < NOTICE_DELAY_TICKS) {
            return false;
        }
        notified = true;
        return true;
    }
}
