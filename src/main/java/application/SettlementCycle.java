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
            PreparedSettlement prepared = create.get();
            pending = Optional.of(prepared);
        }
        return pending.orElseThrow();
    }

    void saveAsync(Executor worker, Executor owner, Consumer<Boolean> finished) {
        PreparedSettlement prepared = pending.orElseThrow();
        CompletableFuture<Void> save = CompletableFuture.runAsync(prepared::save, worker);
        saving = true;
        save.whenCompleteAsync((ignored, failure) -> {
            saving = false;
            boolean saved = Optional.ofNullable(failure).isEmpty();
            finished.accept(saved);
        }, owner);
    }

    Settlement publish(PreparedSettlement prepared) {
        boolean currentToken = pending.filter(token -> token == prepared).isPresent();
        if (!currentToken || !prepared.isSaved()) {
            throw new IllegalStateException("Save this session's prepared settlement first.");
        }
        Settlement paid = prepared.paid();
        published = Optional.of(paid);
        pending = Optional.empty();
        return paid;
    }

    Optional<PreparedSettlement> pending() { return pending; }
    Optional<Settlement> published() { return published; }
    boolean isPaid() { return published.isPresent(); }
    boolean isSaving() { return saving; }
}
