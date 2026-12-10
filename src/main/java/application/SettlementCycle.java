package application;

import domain.model.Settlement;
import java.util.Optional;
import java.util.concurrent.*;
import java.util.function.*;

/** Tracks the prepared, saving and published payment for one hand. */
class SettlementCycle {
    private Optional<PreparedSettlement> pending = Optional.empty();
    private Optional<Settlement> published = Optional.empty();
    private boolean saving;

    PreparedSettlement prepare(Supplier<PreparedSettlement> create) {
        if (pending.isEmpty()) {
            pending = Optional.of(create.get());
        }
        return pending.orElseThrow();
    }

    void saveAsync(Executor worker, Executor owner, Consumer<Boolean> finished) {
        PreparedSettlement prepared = pending.orElseThrow();
        CompletableFuture<Void> save = CompletableFuture.runAsync(prepared::save, worker);
        saving = true;
        save.whenCompleteAsync((ignored, failure) -> {
            saving = false;
            finished.accept(Optional.ofNullable(failure).isEmpty());
        }, owner);
    }

    Settlement publish(PreparedSettlement prepared) {
        if (pending.filter(token -> token == prepared).isEmpty() || !prepared.isSaved()) {
            throw new IllegalStateException("Save this session's prepared settlement first.");
        }
        published = Optional.of(prepared.paid());
        pending = Optional.empty();
        return prepared.paid();
    }

    Optional<PreparedSettlement> pending() { return pending; }
    Optional<Settlement> published() { return published; }
    boolean isPaid() { return published.isPresent(); }
    boolean isSaving() { return saving; }
}
