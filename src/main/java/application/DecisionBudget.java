package application;

import java.util.OptionalLong;
import java.util.function.*;

/** Starts a fresh timeout for each queued bot decision. */
final class DecisionBudget {
    private final LongSupplier nanoTime;
    private final OptionalLong limitNanos;

    /** Desktop decisions may run until explicitly cancelled. */
    DecisionBudget() {
        nanoTime = System::nanoTime;
        limitNanos = OptionalLong.empty();
    }

    DecisionBudget(LongSupplier nanoTime, long limitNanos) {
        if (limitNanos <= 0) {
            throw new IllegalArgumentException("A positive decision budget is required.");
        }
        this.nanoTime = nanoTime;
        this.limitNanos = OptionalLong.of(limitNanos);
    }

    BooleanSupplier startTimer() {
        if (limitNanos.isEmpty()) {
            return () -> false;
        }
        long started = nanoTime.getAsLong();
        return () -> {
            long elapsedNanos = nanoTime.getAsLong() - started;
            return elapsedNanos >= limitNanos.getAsLong();
        };
    }
}
