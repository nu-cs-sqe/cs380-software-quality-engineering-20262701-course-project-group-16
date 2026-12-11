package desktop;

import application.BotFailure;
import application.BotScheduler;
import application.BotTurn;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import domain.model.ActionRequest;
import domain.model.ActionType;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import persistence.SqliteProfileRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("integration")
class DesktopTableLifecycleIntegrationTest {
    private static final Gson JSON = new Gson();
    @TempDir Path directory;
    private final ArrayDeque<Runnable> payments = new ArrayDeque<>();
    private DesktopBridge bridge;
    private String account;

    @Test
    void soloOwnerAndSnapshotSurviveAnUnknownCommandAndAStaleEnginePoll() {
        JsonObject game = startSolo(new FoldingBots(work -> { }), payments::add);
        assertEquals("SOLO", game.get("mode").getAsString());
        assertEquals(1, game.get("handNumber").getAsInt());
        assertEquals(1, game.get("revision").getAsInt());
        assertFalse(game.has("continuationReason"));
        assertEquals(game, ok("hide", Map.of()));
        Map<String, ?> oldPoll = Map.of("engineId", "old", "sequence", game.get("sequence"));
        assertEquals(game, ok("state", oldPoll));
        assertError("Unknown desktop operation.", current("unknown", game, Map.of()));
        assertEquals(game, ok("state", Map.of()));
    }

    @Test
    void onlyAnAcceptedBettingActionAdvancesTheRevisionAndSupersedesTheTurn() {
        JsonObject opening = openHumanTable("400");
        String id = actor(opening).get("accountId").getAsString();
        JsonObject privateReply = data(current("reveal", opening, Map.of("accountId", id)));
        JsonObject unlocked = privateReply.getAsJsonObject("game");
        assertEquals(opening.get("revision"), unlocked.get("revision"));
        assertTrue(unlocked.get("sequence").getAsLong() > opening.get("sequence").getAsLong());
        assertEquals(unlocked, pollFrom(opening));

        Map<String, String> illegalCheck = Map.of("accountId", id, "action", "CHECK");
        assertError("Choose a legal action.", current("act", unlocked, illegalCheck));
        JsonObject unchanged = new JsonObject();
        unchanged.addProperty("unchanged", true);
        assertEquals(unchanged, pollFrom(unlocked));

        Map<String, String> call = Map.of("accountId", id, "action", "CALL");
        JsonObject accepted = data(current("act", unlocked, call));
        long nextRevision = unlocked.get("revision").getAsLong() + 1;
        assertEquals(nextRevision, accepted.get("revision").getAsLong());
        // The action and handoff invalidate the same view before a new snapshot is built.
        long nextSequence = unlocked.get("sequence").getAsLong() + 1;
        assertEquals(nextSequence, accepted.get("sequence").getAsLong());
        assertEquals("CALL", accepted.getAsJsonObject("lastAction").get("action").getAsString());
        assertEquals(accepted, pollFrom(unlocked));

        JsonObject repeated = current("act", unlocked, call);
        assertEquals("STALE_COMMAND", repeated.get("code").getAsString());
        assertEquals(unchanged, pollFrom(accepted));
        assertEquals(accepted, ok("state", Map.of()));
    }

    private JsonObject pollFrom(JsonObject snapshot) {
        Map<String, ?> cursor = Map.of("engineId", snapshot.get("engineId"),
                "sequence", snapshot.get("sequence"));
        return ok("state", cursor);
    }

    @Test
    void rejectedSettlementRetriesOnceAndPublishesAllSeatNames() {
        AtomicBoolean first = new AtomicBoolean(true);
        FoldingBots bots = new FoldingBots(Runnable::run);
        JsonObject game = startSolo(bots, work -> {
            if (first.getAndSet(false)) {
                throw new RejectedExecutionException("Queue full");
            }
            payments.add(work);
        });
        JsonObject failed = finishWithBotFolds(game);
        assertEquals("SETTLEMENT_FAILED", failed.get("lifecycle").getAsString());
        assertError("Only the current human may take this turn.",
                current("reveal", failed, Map.of("accountId", account)));
        JsonObject pending = data(current("retrySettlement", failed, Map.of()));
        assertEquals("SETTLEMENT_PENDING", pending.get("lifecycle").getAsString());
        assertEquals(1, payments.size());
        payments.remove().run();
        JsonObject paid = ok("state", Map.of());
        assertEquals("PAID", paid.get("lifecycle").getAsString());
        assertEquals(pending.get("revision").getAsLong() + 1, paid.get("revision").getAsLong());
        JsonObject result = paid.getAsJsonObject("result");
        assertFalse(result.getAsJsonArray("pots").isEmpty());
        JsonObject finalStacks = result.getAsJsonObject("after");
        assertEquals(6, finalStacks.size());
        for (JsonElement seat : paid.getAsJsonArray("players")) {
            JsonObject player = seat.getAsJsonObject();
            String id = player.get("playerId").getAsString();
            assertEquals(player.get("stack"), finalStacks.get(id));
        }
        JsonObject history = data(current("history", paid, Map.of()));
        assertEquals(1, history.getAsJsonArray("hands").size());
        JsonObject hand = history.getAsJsonArray("hands").get(0).getAsJsonObject();
        for (JsonElement seat : hand.getAsJsonArray("players")) {
            JsonObject player = seat.getAsJsonObject();
            String name = player.get("type").getAsString().equals("HUMAN")
                    ? "Solo" : "Bot " + (player.get("seat").getAsInt() + 1);
            assertEquals(name, player.get("name").getAsString());
            JsonObject live = paid.getAsJsonArray("players").get(player.get("seat").getAsInt())
                    .getAsJsonObject();
            assertEquals(name, live.get("name").getAsString());
        }
        JsonObject funded = paid.getAsJsonObject("funds").getAsJsonObject(account);
        assertTrue(funded.get("canTopUp").getAsBoolean());
        long before = funded.get("tableChips").getAsLong();
        data(current("pauseBots", paid, Map.of()));
        JsonObject toppedUp = data(current("topup", paid,
                Map.of("accountId", account, "amount", "1")));
        assertEquals(before + 1, toppedUp.getAsJsonObject("funds").getAsJsonObject(account)
                .get("tableChips").getAsLong());
        data(current("end", toppedUp, Map.of()));
        assertEquals(1, bots.cancellations);
    }

    @Test
    void aFailedSecondPaymentKeepsTheFirstReplayUntilRetryPublishesBothInOrder() {
        AtomicBoolean rejectNextSave = new AtomicBoolean();
        JsonObject opening = startSolo(new FoldingBots(Runnable::run), work -> {
            if (rejectNextSave.getAndSet(false)) {
                throw new RejectedExecutionException("Storage unavailable");
            }
            payments.add(work);
        });
        finishWithBotFolds(opening);
        payments.remove().run();
        JsonObject paid = ok("state", Map.of());
        JsonArray firstReplay = completedHands(paid);
        assertEquals(1, firstReplay.size());
        assertEquals(opening.get("handId"), firstReplay.get(0).getAsJsonObject().get("handId"));

        rejectNextSave.set(true);
        JsonObject next = data(current("next", paid, Map.of()));
        JsonObject failed = finishWithBotFolds(next);
        assertEquals("SETTLEMENT_FAILED", failed.get("lifecycle").getAsString());
        assertError("Finish the prepared settlement before changing play.",
                current("end", failed, Map.of()));
        assertEquals(firstReplay, completedHands(failed));
        JsonObject retrying = data(current("retrySettlement", failed, Map.of()));
        assertEquals(firstReplay, completedHands(retrying));

        payments.remove().run();
        JsonObject secondPaid = ok("state", Map.of());
        JsonArray hands = completedHands(secondPaid);
        assertEquals(2, hands.size());
        assertEquals(firstReplay.get(0), hands.get(0));
        assertEquals(next.get("handId"), hands.get(1).getAsJsonObject().get("handId"));
    }

    @Test
    void invalidSettlementStateBlocksPaymentAndDisablesRetry() {
        JsonObject game = startSolo(new FoldingBots(Runnable::run), work -> {
            throw new IllegalStateException("Invalid settlement state");
        });
        JsonObject blocked = finishWithBotFolds(game);
        assertEquals("SETTLEMENT_BLOCKED", blocked.get("lifecycle").getAsString());
        assertFalse(blocked.get("paid").getAsBoolean());
        assertError("The current payment has not failed.",
                current("retrySettlement", blocked, Map.of()));
        assertTrue(data(current("history", blocked, Map.of())).getAsJsonArray("hands").isEmpty());
    }

    @Test
    void aPendingSnapshotReadDuringRetryIsSupersededWhenPaymentBecomesBlocked() {
        AtomicBoolean firstAttempt = new AtomicBoolean(true);
        AtomicReference<JsonObject> saving = new AtomicReference<>();
        JsonObject game = startSolo(new FoldingBots(Runnable::run), work -> {
            if (firstAttempt.getAndSet(false)) {
                throw new RejectedExecutionException("Storage unavailable");
            }
            saving.set(ok("state", Map.of()));
            throw new IllegalStateException("Invalid settlement state");
        });
        JsonObject failed = finishWithBotFolds(game);
        assertEquals("SETTLEMENT_FAILED", failed.get("lifecycle").getAsString());

        JsonObject blocked = data(current("retrySettlement", failed, Map.of()));

        assertEquals("SETTLEMENT_PENDING", saving.get().get("lifecycle").getAsString());
        long savingSequence = saving.get().get("sequence").getAsLong();
        assertEquals(failed.get("sequence").getAsLong() + 1, savingSequence);
        assertEquals(savingSequence + 1, blocked.get("sequence").getAsLong());
        assertEquals(failed.get("revision"), saving.get().get("revision"));
        assertEquals(failed.get("revision"), blocked.get("revision"));
        assertEquals("SETTLEMENT_BLOCKED", blocked.get("lifecycle").getAsString());
        Map<String, ?> lastPoll = Map.of("engineId", saving.get().get("engineId"),
                "sequence", saving.get().get("sequence"));
        assertEquals(blocked, ok("state", lastPoll));
    }

    @Test
    void shutdownIgnoresAnInFlightBotAnswer() {
        ArrayDeque<Runnable> deliveries = new ArrayDeque<>();
        FoldingBots bots = new FoldingBots(deliveries::add);
        JsonObject game = startSolo(bots, payments::add);
        if (deliveries.isEmpty()) {
            game = act(game, "CALL");
        }
        assertEquals("BOT_THINKING", game.get("lifecycle").getAsString());
        Runnable late = deliveries.remove();
        bridge.close();
        assertTrue(bots.closed);
        late.run();
        JsonObject stopped = ok("state", Map.of());
        assertEquals(game.get("events"), stopped.get("events"));
        assertEquals(game.get("revision"), stopped.get("revision"));
        assertTrue(deliveries.isEmpty());
        assertTrue(payments.isEmpty());
    }

    @Test
    void commandCapturedBeforeBridgeCloseCannotStartALatePayment() {
        ArrayDeque<Runnable> deliveries = new ArrayDeque<>();
        JsonObject game = startSolo(new FoldingBots(deliveries::add), payments::add);
        for (int foldedBots = 0; foldedBots < 4; foldedBots++) {
            if (deliveries.isEmpty()) {
                act(game, "CALL");
            }
            deliveries.remove().run();
            game = ok("state", Map.of());
        }
        assertFalse(game.get("result").isJsonObject());
        Map<String, ?> lastFold = Map.of("accountId", account, "handId", game.get("handId"),
                "revision", game.get("revision"));

        // At the bridge boundary a captured departure can arrive after shutdown begins.
        bridge.close();
        JsonObject finished = ok("quit", lastFold);
        assertTrue(finished.getAsJsonObject("result").get("uncontested").getAsBoolean());
        assertFalse(finished.get("paid").getAsBoolean());
        assertTrue(payments.isEmpty());
    }

    @Test
    void sharedTableShowsOnlyLegalSeatOptionsAndWagerPresets() {
        JsonObject game = openHumanTable("400");
        assertEquals("SHARED", game.get("mode").getAsString());
        assertEquals("AWAITING_ACTION", game.get("lifecycle").getAsString());
        assertFalse(game.has("privateOwner"));
        JsonObject first = actor(game);
        String id = first.get("accountId").getAsString();
        assertTrue(options(game, first).get("canLeave").getAsBoolean());
        assertFalse(options(game, first).has("disclosure"));
        assertError("Switch to this seat before viewing its hand.",
                current("act", game, Map.of("accountId", id, "action", "FOLD")));
        JsonObject switched = data(current("switchOwner", game,
                Map.of("accountId", id, "password", "poker123")));
        assertEquals(id, switched.get("privateOwner").getAsString());
        assertError("Choose a legal wager.", current("wagerQuote", game,
                Map.of("engineId", game.get("engineId"), "target", "1")));
        game = sharedAction(game, Map.of("action", "RAISE", "target", "151"));
        JsonObject legal = game.getAsJsonObject("legal");
        assertFalse(legal.get("allInCall").getAsBoolean());
        assertEquals(2, legal.getAsJsonArray("presets").size());
        JsonObject allIn = legal.getAsJsonArray("presets").get(1).getAsJsonObject();
        assertEquals("ALL_IN", allIn.get("label").getAsString());
        assertEquals("400", allIn.get("target").getAsString());
        game = sharedAction(game, Map.of("action", "RAISE", "target", "400"));
        assertTrue(game.getAsJsonObject("legal").get("allInCall").getAsBoolean());
    }

    @Test
    void completedHandsSeparateReservedFundsFromChipBalancesAndResetUponReopen() {
        JsonObject game = openHumanTable("2000");
        assertTrue(completedHands(game).isEmpty());
        assertFalse(game.has("continuationReason"));
        for (JsonElement value : game.getAsJsonObject("funds").asMap().values()) {
            assertFalse(value.getAsJsonObject().get("canTopUp").getAsBoolean());
        }
        JsonObject departed = actor(game);
        String departedId = departed.get("accountId").getAsString();
        game = data(current("quit", game, Map.of("accountId", departedId)));
        JsonObject quitter = game.getAsJsonArray("players").get(departed.get("seat").getAsInt())
                .getAsJsonObject();
        assertEquals("DEPARTED", quitter.get("status").getAsString());
        assertFalse(options(game, quitter).get("canLeave").getAsBoolean());
        assertEquals("DEFERRED", options(game, quitter).get("disclosure").getAsString());
        JsonObject remaining = actor(game);
        for (int fold = 0; fold < 4; fold++) {
            game = sharedAction(game, Map.of("action", "FOLD"));
        }
        assertEquals("SETTLEMENT_PENDING", game.get("lifecycle").getAsString());
        assertFalse(options(game, remaining).get("canLeave").getAsBoolean());
        assertFalse(options(game, remaining).has("disclosure"));
        payments.remove().run();
        JsonObject paid = ok("state", Map.of());
        assertTrue(options(paid, remaining).get("canLeave").getAsBoolean());
        assertEquals("OPTIONAL", options(paid, remaining).get("disclosure").getAsString());
        String returningAccount = remaining.get("accountId").getAsString();
        JsonObject unlocked = data(current("switchOwner", paid,
                Map.of("accountId", returningAccount, "password", "poker123")));
        assertEquals(returningAccount, unlocked.get("privateOwner").getAsString());

        JsonObject second = data(current("next", unlocked, Map.of()));
        assertEquals(2, second.get("handNumber").getAsInt());
        assertFalse(second.has("privateOwner"));
        assertError("Switch to this seat before viewing its hand.",
                current("inspect", second, Map.of("accountId", returningAccount)));
        for (int fold = 0; fold < 5 && !second.get("result").isJsonObject(); fold++) {
            second = sharedAction(second, Map.of("action", "FOLD"));
        }
        payments.remove().run();
        JsonObject end = ok("state", Map.of());
        assertEquals(2, completedHands(end).size());
        data(current("end", end, Map.of()));
        assertError("Start a table first.", current("end", end, Map.of()));
        assertError("Start a table first.", call("state", Map.of()));
        assertError("Start a table first.", current("history", end, Map.of()));
        Map<String, ?> underfunded = Map.of("accountId", departedId, "buyIn", "399");
        assertError("Buy-in must be at least 400 and fit the balance.",
                call("start", Map.of("seats", List.of(underfunded))));
        assertEquals(new JsonObject(), ok("openTable", Map.of()));
        JsonObject fresh = ok("start", Map.of("seats",
                List.of(Map.of("accountId", departedId, "buyIn", "400"))));
        assertTrue(completedHands(fresh).isEmpty());
        assertEquals(end.get("engineId"), fresh.get("engineId"));
        assertTrue(fresh.get("sequence").getAsLong() > end.get("sequence").getAsLong());
        assertEquals(fresh, pollFrom(end));
        Map<String, ?> staleHand = Map.of("handId", end.get("handId"),
                "revision", fresh.get("revision"));
        assertEquals("STALE_COMMAND", call("history", staleHand).get("code").getAsString());
        assertEquals("STALE_COMMAND", call("end", staleHand).get("code").getAsString());
        assertEquals(fresh, ok("state", Map.of()));
    }

    private JsonArray completedHands(JsonObject game) {
        JsonObject history = data(current("history", game, Map.of()));
        return history.getAsJsonArray("hands");
    }

    @Test
    void showdownTransfersTheScreenToEveryNextClaimant() {
        JsonObject game = openHumanTable("400");
        int button = -1;
        for (JsonElement value : game.getAsJsonArray("players")) {
            JsonObject player = value.getAsJsonObject();
            if ("BTN".equals(player.get("role").getAsString())) {
                button = player.get("seat").getAsInt();
            }
        }
        assertTrue(button >= 0);
        assertEquals("SB", roleAt(game, (button + 1) % 6));
        assertEquals("BB", roleAt(game, (button + 2) % 6));
        for (int action = 0; action < 24 && !game.has("showActor"); action++) {
            String passive = game.getAsJsonObject("legal").get("call").getAsInt() == 0
                    ? "CHECK" : "CALL";
            game = sharedAction(game, Map.of("action", passive));
            assertFalse(game.has("privateOwner"));
        }
        assertEquals("AWAITING_DISCLOSURE", game.get("lifecycle").getAsString());
        for (int choice = 0; choice < 5; choice++) {
            String expected = game.get("showActor").getAsString();
            JsonObject player = game.getAsJsonArray("players").asList().stream()
                    .map(JsonElement::getAsJsonObject)
                    .filter(seat -> expected.equals(seat.get("playerId").getAsString()))
                    .findFirst().orElseThrow();
            String id = player.get("accountId").getAsString();
            assertFalse(options(game, player).get("canLeave").getAsBoolean());
            assertEquals("REQUIRED", options(game, player).get("disclosure").getAsString());
            JsonObject handoff = data(current("handoff", game, Map.of("accountId", id)));
            assertEquals(id, handoff.get("privateOwner").getAsString());
            game = data(current("disclose", handoff, Map.of("accountId", id, "choice", "MUCK")));
            assertEquals("MUCKED", game.getAsJsonObject("visibility").get(expected).getAsString());
            if (choice < 4) {
                assertFalse(game.has("privateOwner"));
            }
        }
        assertEquals("SETTLEMENT_PENDING", game.get("lifecycle").getAsString());
    }

    @Test
    void finishingABotTurnLocksThePreviousHumanOwnersCards() {
        ArrayDeque<Runnable> decisions = new ArrayDeque<>();
        connect(new FoldingBots(decisions::add), payments::add);
        String north = ok("register", Map.of("name", "North", "password", "poker123"))
                .get("accountId").getAsString();
        String south = ok("register", Map.of("name", "South", "password", "poker123"))
                .get("accountId").getAsString();
        JsonObject game = ok("start", Map.of("seats", List.of(
                Map.of("accountId", north, "seat", 0, "buyIn", "400"),
                Map.of("accountId", south, "seat", 3, "buyIn", "400"))));
        if (decisions.isEmpty()) {
            game = sharedAction(game, Map.of("action", "CALL"));
        }
        int bot = game.get("actor").getAsInt();
        String next = bot < 3 ? south : north;
        String other = next.equals(north) ? south : north;
        JsonObject switched = data(current("switchOwner", game,
                Map.of("accountId", other, "password", "poker123")));
        assertEquals(other, switched.get("privateOwner").getAsString());
        for (int turns = 0; turns < 2 && !decisions.isEmpty(); turns++) {
            decisions.remove().run();
        }
        JsonObject nextTurn = ok("state", Map.of());
        assertEquals(next, actor(nextTurn).get("accountId").getAsString());
        assertFalse(nextTurn.has("privateOwner"));
    }

    private String roleAt(JsonObject game, int seat) {
        return game.getAsJsonArray("players").get(seat).getAsJsonObject().get("role").getAsString();
    }

    private JsonObject sharedAction(JsonObject game, Map<String, String> action) {
        String id = actor(game).get("accountId").getAsString();
        data(current("reveal", game, Map.of("accountId", id)));
        Map<String, Object> fields = new LinkedHashMap<>(action);
        fields.put("accountId", id);
        return data(current("act", game, fields));
    }

    private JsonObject actor(JsonObject game) {
        return game.getAsJsonArray("players").get(game.get("actor").getAsInt()).getAsJsonObject();
    }

    private JsonObject options(JsonObject game, JsonObject player) {
        return game.getAsJsonObject("seatOptions").getAsJsonObject(
                player.get("playerId").getAsString());
    }

    private JsonObject openHumanTable(String buyIn) {
        connect(new FoldingBots(Runnable::run), payments::add);
        List<Map<String, String>> seats = new ArrayList<>();
        for (int seat = 0; seat < 6; seat++) {
            String id = ok("register", Map.of("name", "Seat " + seat, "password", "poker123"))
                    .get("accountId").getAsString();
            seats.add(Map.of("accountId", id, "buyIn", buyIn));
        }
        return ok("start", Map.of("seats", seats, "manualShowdown", true));
    }

    private void connect(BotScheduler bots, Executor storage) {
        SqliteProfileRepository store = new SqliteProfileRepository(directory);
        bridge = new DesktopBridge(store, DesktopBridgeIntegrationTest.controllerProfiles(store),
                Instant::now, bots, storage, Runnable::run);
    }

    private JsonObject startSolo(BotScheduler bots, Executor storage) {
        connect(bots, storage);
        account = ok("register", Map.of("name", "Solo", "password", "poker123"))
                .get("accountId").getAsString();
        return ok("start", Map.of("seats", List.of(Map.of("accountId", account, "buyIn", "400"))));
    }

    private JsonObject finishWithBotFolds(JsonObject game) {
        return game.get("result").isJsonObject() ? game : act(game, "CALL");
    }

    private JsonObject act(JsonObject game, String action) {
        data(current("reveal", game, Map.of("accountId", account)));
        return data(current("act", game, Map.of("accountId", account, "action", action)));
    }

    private JsonObject current(String op, JsonObject game, Map<String, ?> fields) {
        Map<String, Object> command = new LinkedHashMap<>(fields);
        command.put("handId", game.get("handId"));
        command.put("revision", game.get("revision"));
        return call(op, command);
    }

    private JsonObject ok(String op, Map<String, ?> fields) {
        return data(call(op, fields));
    }

    private JsonObject call(String op, Map<String, ?> fields) {
        JsonObject command = JSON.toJsonTree(fields).getAsJsonObject();
        command.addProperty("op", op);
        return JSON.fromJson(bridge.respond(command.toString()), JsonObject.class);
    }

    private static JsonObject data(JsonObject reply) {
        assertTrue(reply.get("ok").getAsBoolean(), reply::toString);
        return reply.getAsJsonObject("data");
    }

    private static void assertError(String message, JsonObject reply) {
        assertFalse(reply.get("ok").getAsBoolean());
        assertEquals(message, reply.get("error").getAsString());
    }

    private static final class FoldingBots implements BotScheduler {
        private final Executor delivery;
        private boolean closed;
        private int cancellations;

        FoldingBots(Executor delivery) {
            this.delivery = delivery;
        }

        @Override
        public void start(BotTurn turn, Consumer<ActionRequest> accepted,
                Consumer<BotFailure> failed) {
            ActionRequest fold = new ActionRequest(turn.getView().getViewerId(), ActionType.FOLD);
            delivery.execute(() -> accepted.accept(fold));
        }

        @Override public void cancel() { cancellations++; }
        @Override public void close() { closed = true; }
    }
}
