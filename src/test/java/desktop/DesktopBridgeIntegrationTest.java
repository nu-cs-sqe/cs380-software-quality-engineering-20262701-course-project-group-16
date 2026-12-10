package desktop;

import application.BotFailure;
import application.BotScheduler;
import application.BotTurn;
import application.HandCompletion;
import application.ProfileService;
import application.TableAccountStore;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import domain.model.ActionRequest;
import domain.model.ActionType;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import persistence.SqliteProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DesktopBridgeIntegrationTest {
    private static final Gson JSON = new Gson();
    @TempDir Path directory;
    private DesktopBridge bridge;
    private final BotJobs botJobs = new BotJobs();
    private final ArrayDeque<Runnable> payments = new ArrayDeque<>();

    @BeforeEach
    void connect() {
        bridge = new DesktopBridge(directory, Instant::now, botJobs, payments::add, Runnable::run);
    }

    @Test
    void identityIsPublicButAccountDataRequiresPasswordAfterLogoutOrRestart() {
        String name = "庄家 \"North\"";
        JsonObject account = register(name);
        String id = account.get("id").getAsString();
        assertEquals("2000", account.get("balance").getAsString());
        assertTrue(account.getAsJsonArray("history").isEmpty());
        assertEquals(0, account.getAsJsonObject("metrics").get("handsPlayed").getAsLong());
        JsonObject identity = call("profiles").getAsJsonArray("data").get(0).getAsJsonObject();
        assertEquals(2, identity.size());
        assertEquals(name, identity.get("name").getAsString());
        ok("logout", "id", id);
        reject("overview", "id", id);
        reject("login", "id", id, "password", "wrong-password");
        ok("login", "id", id, "password", "poker123");
        connect();
        reject("overview", "id", id);
        assertEquals(name, ok("login", "id", id, "password", "poker123").get("name").getAsString());
    }

    @Test
    void registrationAndLoginValidateThePasswordFieldBeforeTheIdentityField() {
        assertError("Invalid or missing field: password.", call("register"));
        assertError("Invalid or missing field: password.", call("login"));
        assertError("Invalid or missing field: name.", call("register", "password", "poker123"));
        assertError("Invalid or missing field: id.", call("login", "password", "poker123"));
        assertTrue(call("profiles").getAsJsonArray("data").isEmpty());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {0, 1, 2, 3, 4, 5})
    void soloOwnerCanInspectOnlyTheirSelectedSeatWithoutAnotherPassword(int seat) {
        String owner = register("Solo").get("id").getAsString();
        String outsider = register("Visitor").get("id").getAsString();
        var selection = Map.of("id", owner, "buyIn", "500", "seat", seat);
        reject("start", "seats", List.of(selection, selection));
        JsonObject game = ok("start", "seats", List.of(selection));
        var seats = game.getAsJsonArray("players");
        assertEquals(owner, seats.get(seat).getAsJsonObject().get("accountId").getAsString());
        assertEquals(5, seats.asList().stream().map(value -> value.getAsJsonObject())
                .filter(player -> "BOT".equals(player.get("type").getAsString())).count());
        assertEquals(2, turn(game, "inspect", "id", owner).getAsJsonArray("cards").size());
        rejectTurn(game, "inspect", "id", outsider);
        reject("start", "seats", List.of(selection));
        assertTrue(game.getAsJsonObject("shown").isEmpty());
        assertEquals(3, game.getAsJsonArray("events").size());
    }

    @Test
    void selectedSeatsBindAccountsIrrespectiveOfJoinOrderAndRejectConflicts() {
        String first = register("First").get("id").getAsString();
        String second = register("Second").get("id").getAsString();
        var seatFive = Map.of("id", first, "buyIn", "400", "seat", 5);
        for (int invalid : List.of(-1, 5, 6)) {
            reject("start", "seats", List.of(seatFive,
                    Map.of("id", second, "buyIn", "600", "seat", invalid)));
        }
        JsonObject game = ok("start", "seats", List.of(seatFive,
                Map.of("id", second, "buyIn", "600", "seat", 2)));
        var seats = game.getAsJsonArray("players");
        assertEquals(first, seats.get(5).getAsJsonObject().get("accountId").getAsString());
        assertEquals(second, seats.get(2).getAsJsonObject().get("accountId").getAsString());
        rejectTurn(game, "inspect", "id", first);
        rejectTurn(game, "inspect", "id", second);
    }

    @Test
    void idleSeatExpiresAtThirtyMinutesAndOnlyItsOwnerCanResumeIt() {
        var time = new java.util.concurrent.atomic.AtomicReference<>(java.time.Instant.EPOCH);
        bridge = new DesktopBridge(directory, time::get, botJobs, payments::add, Runnable::run);
        String owner = register("Sage").get("id").getAsString();
        JsonObject game = ok("start", "seats", List.of(Map.of("id", owner, "buyIn", "400")));
        time.set(time.get().plusSeconds(1799));
        JsonObject privateRead = turn(game, "inspect", "id", owner);
        time.set(time.get().plusSeconds(1800));
        JsonObject expired = call("inspect", turnArgs(game, new Object[]{"id", owner}));
        assertFalse(expired.get("ok").getAsBoolean());
        assertTrue(expired.has("code"));
        assertEquals("AUTH_REQUIRED", expired.get("code").getAsString());
        rejectTurn(game, "switchOwner", "id", owner, "password", "incorrect");
        assertFalse(ok("state").has("privateOwner"));
        assertTrue(ok("state").getAsJsonObject("shown").isEmpty());
        turn(game, "switchOwner", "id", owner, "password", "poker123");
        assertEquals(privateRead, turn(game, "inspect", "id", owner));
    }

    @Test
    void defaultRiverTablesLiveHandsAndPaysOnlyOnce() {
        List<Map<String, String>> seats = new ArrayList<>();
        for (int seat = 0; seat < 6; seat++) {
            seats.add(Map.of("id", register("River " + seat).get("id").getAsString(),
                    "buyIn", "400"));
        }
        JsonObject game = ok("start", "seats", seats);
        String folder = actor(game).get("id").getAsString();
        game = humanAction(game, "FOLD");
        for (int action = 0; action < 24 && !game.get("result").isJsonObject(); action++) {
            game = passive(game);
        }
        assertFalse(game.has("showActor"));
        assertEquals(5, game.getAsJsonObject("shown").size());
        assertFalse(game.getAsJsonObject("shown").has(folder));
        JsonObject paid = completeAutomaticPayment(game);
        rejectTurn(paid, "retrySettlement");
        assertEquals(paid, ok("state"));
        for (var winner : paid.getAsJsonObject("result").getAsJsonArray("winners")) {
            assertEquals(5, paid.getAsJsonObject("winningCards")
                    .getAsJsonArray(winner.getAsString()).size());
        }
    }

    @Test
    void malformedInputReturnsOneSanitizedResponseAndKeepsProcessing() {
        for (String invalid : List.of("[]", "{", "{} garbage", "{\"op\":null}")) {
            JsonObject reply = parse(bridge.respond(invalid));
            assertFalse(reply.get("ok").getAsBoolean());
            assertTrue(reply.get("error").isJsonPrimitive());
        }
        JsonObject failed = call("register", "name", "A", "password", "secret-too-long-xxx");
        assertFalse(failed.get("ok").getAsBoolean());
        assertFalse(failed.toString().contains("secret-too-long-xxx"));
        assertTrue(call("profiles").getAsJsonArray("data").isEmpty());
    }

    @Test
    void onlyCurrentHumanMaySeeCardsOrActAndOldSnapshotsCannotReplay() {
        JsonObject game = fullTable();
        assertFalse(game.has("privateOwner"));
        assertFalse(game.has("showActor"));
        assertFalse(game.has("runout"));
        JsonObject actor = actor(game);
        JsonArray players = game.getAsJsonArray("players");
        String id = actor.get("accountId").getAsString();
        int otherSeat = (game.get("actor").getAsInt() + 1) % players.size();
        String other = players.get(otherSeat).getAsJsonObject().get("accountId").getAsString();
        reject("logout", "id", id);
        reject("start", "seats", List.of(Map.of("id", id, "buyIn", "400")));
        rejectTurn(game, "reveal", "id", other);
        JsonObject shown = turn(game, "reveal", "id", id);
        assertEquals(2, shown.getAsJsonArray("hole").size());
        assertEquals(id, shown.get("privateOwner").getAsString());
        assertTrue(shown.has("validForMillis"));
        assertEquals(1_800_000, shown.get("validForMillis").getAsLong());
        assertEquals(2, shown.getAsJsonArray("hole").get(0).getAsJsonObject().size());
        assertTrue(ok("state").getAsJsonArray("hole").isEmpty());
        JsonObject concealed = ok("hide");
        assertTrue(concealed.getAsJsonArray("hole").isEmpty());
        assertFalse(concealed.has("privateOwner"));
        rejectTurn(game, "act", "id", other, "action", "FOLD");
        assertEquals("", game.get("lastAction").getAsString());
        JsonObject raised = turn(game, "act", "id", id, "action", "RAISE", "target", "300");
        JsonObject last = raised.getAsJsonObject("lastAction");
        assertEquals(actor.get("name"), last.get("name"));
        assertEquals("RAISE", last.get("action").getAsString());
        assertEquals("300", last.get("amount").getAsString());
        assertEquals("300", last.get("target").getAsString());
        JsonObject shortRaise = raised.getAsJsonObject("legal");
        assertEquals("400", shortRaise.get("min").getAsString());
        assertEquals("400", shortRaise.get("max").getAsString());
        String nextId = actor(raised).get("accountId").getAsString();
        JsonObject allIn = turn(raised, "act", "id", nextId, "action", "RAISE", "target", "400");
        assertTrue(allIn.getAsJsonObject("lastAction").get("allIn").getAsBoolean());
        rejectTurn(game, "act", "id", id, "action", "FOLD");
        rejectTurn(game, "reveal", "id", id);
        assertTrue(ok("state").getAsJsonArray("hole").isEmpty());
    }

    @Test
    void foldedOwnerCanInspectPrivatelyAndDeferShowingUntilTheHandEnds() {
        JsonObject game = fullTable();
        JsonObject folder = actor(game);
        String id = folder.get("accountId").getAsString();
        String player = folder.get("id").getAsString();
        game = humanAction(game, "FOLD");
        String next = actor(game).get("accountId").getAsString();
        rejectTurn(game, "inspect", "id", id);
        rejectTurn(game, "inspect", "id", next);
        rejectTurn(game, "switchOwner", "id", next, "password", "incorrect");
        turn(game, "switchOwner", "id", id, "password", "poker123");
        JsonArray own = turn(game, "inspect", "id", id)
                .getAsJsonArray("cards");
        assertEquals(2, own.size());
        game = turn(game, "disclose", "id", id, "choice", "SHOW");
        assertFalse(game.getAsJsonObject("shown").has(player));
        for (int i = 0; i < 4; i++) {
            game = humanAction(game, "FOLD");
        }
        assertEquals(own, game.getAsJsonObject("shown").get(player));
        game = completeAutomaticPayment(game);
        assertEquals(0, game.getAsJsonObject("result").getAsJsonObject("payouts")
                .get(player).getAsInt());
        JsonArray events = turn(game, "history").getAsJsonArray("hands").get(0)
                .getAsJsonObject().getAsJsonArray("events");
        assertEquals("OPEN", events.get(0).getAsJsonObject().get("kind").getAsString());
        assertEquals("SMALL_BLIND", events.get(1).getAsJsonObject().get("kind").getAsString());
        assertEquals("BIG_BLIND", events.get(2).getAsJsonObject().get("kind").getAsString());
        List<JsonObject> journal = new ArrayList<>();
        events.forEach(event -> journal.add(event.getAsJsonObject()));
        List<JsonObject> reveals = journal.stream()
                .filter(event -> event.get("kind").getAsString().equals("VOLUNTARILY_SHOWN"))
                .collect(java.util.stream.Collectors.toList());
        assertEquals(1, reveals.size());
        JsonObject disclosed = reveals.get(0);
        assertEquals(player, disclosed.get("id").getAsString());
        assertEquals(own, disclosed.get("cards"));
        List<JsonObject> beforeDisclosure = journal.subList(0, journal.indexOf(disclosed));
        assertEquals(5, beforeDisclosure.stream()
                .filter(event -> event.get("kind").getAsString().equals("FOLD")).count());
        assertTrue(beforeDisclosure.stream().noneMatch(event -> event.has("cards")));
    }

    @Test
    void seatBadgesRetainEachPlayersLatestActionOnlyOnTheCurrentStreet() {
        JsonObject game = fullTable();
        assertTrue(game.getAsJsonObject("streetActions").isEmpty());
        String first = actor(game).get("id").getAsString();
        game = humanAction(game, "CALL");
        String second = actor(game).get("id").getAsString();
        game = humanAction(game, "RAISE", "target", "40");
        assertEquals("CALL", game.getAsJsonObject("streetActions").get(first).getAsString());
        assertEquals("RAISE", game.getAsJsonObject("streetActions").get(second).getAsString());
        while (!actor(game).get("id").getAsString().equals(first)) {
            game = humanAction(game, "CALL");
        }
        game = humanAction(game, "CALL");
        assertEquals("FLOP", game.get("phase").getAsString());
        assertTrue(game.getAsJsonObject("streetActions").isEmpty());
        String bettor = actor(game).get("id").getAsString();
        game = humanAction(game, "BET", "target", "20");
        assertEquals("BET", ok("state").getAsJsonObject("streetActions").get(bettor).getAsString());
        game = humanAction(game, "CALL");
        assertEquals("BET", game.getAsJsonObject("streetActions").get(bettor).getAsString());
        game = humanAction(game, "RAISE", "target", "60");
        while (!actor(game).get("id").getAsString().equals(bettor)) {
            game = humanAction(game, "CALL");
        }
        game = humanAction(game, "CALL");
        assertEquals("CALL", game.getAsJsonObject("streetActions").get(bettor).getAsString());
    }

    @Test
    void wagerQuotesUseTheCommitmentAndAreBoundToTheCurrentRevision() {
        JsonObject game = fullTable();
        for (int call = 0; call < 4; call++) {
            game = humanAction(game, "CALL");
        }
        JsonObject actor = actor(game);
        assertEquals("SB", actor.get("role").getAsString());
        assertEquals("10", actor.get("round").getAsString());

        JsonObject legal = game.getAsJsonObject("legal");
        assertEquals("10", legal.get("call").getAsString());
        assertPreset(legal, 0, "halfPot", "80");
        assertPreset(legal, 1, "threeQuarterPot", "110");
        assertPreset(legal, 2, "fullPot", "140");
        assertPreset(legal, 3, "ALL_IN", "400");
        String engine = game.get("engineId").getAsString();
        JsonObject quoted = turn(game, "wagerQuote", "engineId", engine, "target", "60");
        assertEquals(parse("{\"cost\":\"50\",\"remaining\":\"340\"}"), quoted.get("quote"));
        assertEquals(game.get("revision"), quoted.get("revision"));
        rejectTurn(game, "wagerQuote", "engineId", engine, "target", "401");
        rejectTurn(game, "wagerQuote", "engineId", "other", "target", "60");

        humanAction(game, "CALL");
        rejectTurn(game, "wagerQuote", "engineId", engine, "target", "60");
    }

    private static void assertPreset(JsonObject legal, int index, String label, String target) {
        JsonObject preset = legal.getAsJsonArray("presets").get(index).getAsJsonObject();
        assertEquals(label, preset.get("label").getAsString());
        assertEquals(target, preset.get("target").getAsString());
    }

    @Test
    void unchangedStateReadsDoNotRenewAuthenticationOrRevealCards() {
        AtomicReference<Instant> time = new AtomicReference<>(Instant.EPOCH);
        bridge = new DesktopBridge(directory, time::get, botJobs, payments::add, Runnable::run);
        String id = register("Observer").get("id").getAsString();
        JsonObject game = ok("start", "seats", List.of(Map.of("id", id, "buyIn", "400")));
        JsonObject current = ok("state");
        String engine = current.get("engineId").getAsString();
        long sequence = current.get("sequence").getAsLong();

        time.set(Instant.EPOCH.plusSeconds(1799));
        assertEquals(parse("{\"unchanged\":true}"),
                ok("state", "engineId", engine, "sequence", sequence));
        time.set(Instant.EPOCH.plusSeconds(1800));
        JsonObject expired = ok("state", "engineId", engine, "sequence", sequence);

        assertEquals(game.get("revision"), expired.get("revision"));
        assertFalse(expired.has("privateOwner"));
        assertTrue(expired.getAsJsonArray("hole").isEmpty());
        assertTrue(expired.get("sequence").getAsLong() > sequence);
        rejectTurn(game, "inspect", "id", id);
    }

    private JsonObject humanAction(JsonObject game, String action, Object... fields) {
        String id = actor(game).get("accountId").getAsString();
        List<Object> args = new ArrayList<>(List.of("id", id, "action", action));
        args.addAll(List.of(fields));
        return turn(game, "act", args.toArray());
    }

    @Test
    void settledLedgerPersistsTopUpsDoNotChangeHandAndNextHandGetsANewId() {
        JsonObject game = fullTable();
        String original = game.get("handId").getAsString();
        rejectTurn(game, "end");
        rejectTurn(game, "next");
        for (int fold = 0; fold < 5; fold++) {
            String id = actor(game).get("accountId").getAsString();
            game = turn(game, "act", "id", id, "action", "FOLD");
        }
        assertEquals(-1, game.get("actor").getAsInt());
        assertTrue(game.getAsJsonObject("result").get("uncontested").getAsBoolean());
        JsonObject paid = completeAutomaticPayment(game);
        rejectTurn(game, "retrySettlement");
        JsonObject winner = paid.getAsJsonObject("result");
        String winnerId = winner.getAsJsonArray("winners").get(0).getAsString();
        assertEquals("20", winner.getAsJsonObject("payouts").get(winnerId).getAsString());
        assertEquals("10", winner.getAsJsonObject("refunds").get(winnerId).getAsString());
        assertEquals("400", winner.getAsJsonObject("before").get(winnerId).getAsString());
        long total = 0;
        for (var item : paid.getAsJsonArray("players")) {
            JsonObject seat = item.getAsJsonObject();
            String id = seat.get("accountId").getAsString();
            JsonObject details = ok("overview", "id", id);
            total += details.get("balance").getAsLong();
            assertEquals(1, details.getAsJsonArray("history").size());
            assertEquals(1, details.getAsJsonObject("metrics").get("handsPlayed").getAsInt());
        }
        assertEquals(12000, total);
        String id = paid.getAsJsonArray("players").get(0).getAsJsonObject()
                .get("accountId").getAsString();
        JsonObject funded = turn(paid, "topup", "id", id, "amount", "100");
        assertEquals(winner, funded.getAsJsonObject("result"));
        String departing = paid.getAsJsonArray("players").get(1).getAsJsonObject()
                .get("accountId").getAsString();
        JsonObject afterDeparture = turn(funded, "quit", "id", departing);
        JsonObject next = turn(afterDeparture, "next");
        assertNotEquals(original, next.get("handId").getAsString());
        assertEquals("BOT", next.getAsJsonArray("players").get(1).getAsJsonObject()
                .get("type").getAsString());
        assertTrue(next.getAsJsonArray("hole").isEmpty());
    }

    @Test
    void acceptedHumanWagerStartsTheNextBotWithoutAnotherCommand() {
        String id = register("Human").get("id").getAsString();
        JsonObject game = ok("start", "seats", List.of(Map.of("id", id, "buyIn", "400")));
        while (actor(game).get("type").getAsString().equals("BOT")) {
            botJobs.runNext();
            game = ok("state");
        }
        JsonObject acted = humanAction(game, "RAISE", "target", "40");
        assertEquals("BOT_THINKING", acted.get("lifecycle").getAsString());

        botJobs.chooseFold();
        for (int turn = 0; turn < 5; turn++) {
            botJobs.runNext();
        }
        assertTrue(botJobs.isIdle());

        JsonObject finished = ok("state");
        assertEquals(acted.get("revision").getAsLong() + 5, finished.get("revision").getAsLong());
        assertTrue(finished.getAsJsonObject("result").get("uncontested").getAsBoolean());
        assertTrue(finished.getAsJsonArray("hole").isEmpty());
    }

    @Test
    void openingTableOptionsLetsAnInFlightBotFinishThenPausesItsSuccessor() {
        String id = register("Human").get("id").getAsString();
        JsonObject game = ok("start", "seats", List.of(Map.of("id", id, "buyIn", "400")));
        while (actor(game).get("type").getAsString().equals("BOT")) {
            botJobs.runNext();
            game = ok("state");
        }
        JsonObject wagered = humanAction(game, "RAISE", "target", "40");
        JsonObject paused = turn(wagered, "pauseBots");
        assertTrue(paused.get("botsPaused").getAsBoolean());

        botJobs.runNext();
        assertTrue(botJobs.isIdle());
        JsonObject stopped = ok("state");
        assertEquals(wagered.get("revision").getAsLong() + 1, stopped.get("revision").getAsLong());
        assertEquals("BOT", actor(stopped).get("type").getAsString());
        assertFalse(turn(stopped, "resumeBots").get("botsPaused").getAsBoolean());
        assertFalse(botJobs.isIdle());
    }

    @Test
    void failedBotWaitsForAnExplicitRetryWithoutConsumingAnotherJob() {
        String id = register("Observer").get("id").getAsString();
        JsonObject game = ok("start", "seats", List.of(Map.of("id", id, "buyIn", "400")));
        if (actor(game).get("type").getAsString().equals("HUMAN")) {
            game = humanAction(game, "RAISE", "target", "40");
        }
        JsonObject thinking = game;

        botJobs.failNext();
        JsonObject failed = ok("state");
        assertEquals("BOT_FAILED", failed.get("lifecycle").getAsString());
        assertEquals("FAILED", failed.get("botFailure").getAsString());
        assertEquals(thinking.get("revision"), failed.get("revision"));
        assertEquals(thinking.get("events"), failed.get("events"));
        assertEquals(failed, ok("state"));
        assertTrue(botJobs.isIdle());

        JsonObject retried = turn(failed, "retryBot");
        assertEquals("BOT_THINKING", retried.get("lifecycle").getAsString());
        botJobs.runNext();
        JsonObject resumed = ok("state");
        assertEquals(failed.get("revision").getAsLong() + 1, resumed.get("revision").getAsLong());
    }

    @Test
    void botActionsPublishOnlyPublicStateAndOnlyPaidTablesCanClose() {
        String id = register("Human").get("id").getAsString();
        reject("start", "seats", List.of(Map.of("id", id, "buyIn", "399")));
        reject("start", "seats", List.of(Map.of("id", id, "buyIn", "400.5")));
        JsonObject game = ok("start", "seats", List.of(Map.of("id", id, "buyIn", "400")));
        int bots = 0;
        while (!game.get("result").isJsonObject()) {
            JsonObject seat = actor(game);
            if (seat.get("type").getAsString().equals("HUMAN")) {
                game = turn(game, "act", "id", id, "action", "FOLD");
            } else {
                rejectTurn(game, "reveal", "id", id);
                rejectTurn(game, "act", "id", id, "action", "CALL");
                botJobs.runNext();
                JsonObject next = ok("state");
                assertTrue(next.getAsJsonArray("hole").isEmpty());
                assertEquals(seat.get("id"), next.getAsJsonObject("lastAction").get("playerId"));
                if (next.get("phase").equals(game.get("phase"))) {
                    String botId = seat.get("id").getAsString();
                    assertEquals(next.getAsJsonObject("lastAction").get("action"),
                            next.getAsJsonObject("streetActions").get(botId));
                }
                assertEquals(game.get("revision").getAsInt() + 1, next.get("revision").getAsInt());
                game = next;
                bots++;
            }
        }
        assertTrue(bots > 0);
        JsonObject paid = completeAutomaticPayment(game);
        JsonObject departed = turn(paid, "quit", "id", id);
        assertFalse(departed.get("canNext").getAsBoolean());
        assertEquals("noHumans", departed.get("continuationReason").getAsString());
        assertEquals("0", departed.getAsJsonObject("funds").getAsJsonObject(id)
                .get("tableChips").getAsString());
        rejectTurn(departed, "next");
        JsonObject beforeRestart = ok("overview", "id", id);
        turn(departed, "end");
        reject("state");
        ok("logout", "id", id);
        connect();
        JsonObject reopened = ok("login", "id", id, "password", "poker123");
        assertEquals(beforeRestart.get("balance"), reopened.get("balance"));
        assertEquals(beforeRestart.get("history"), reopened.get("history"));
    }

    @Test
    void recoveryProjectsOrderedIdentifiersAndPersistsSingleReward() throws SQLException {
        String id = register("Short Stack").get("id").getAsString();
        setBalance(id, 0);
        reject("recovery", "id", "unknown");
        JsonObject quiz = ok("recovery", "id", id);
        JsonObject repeated = ok("recovery", "id", id);
        String challenge = quiz.get("challengeId").getAsString();
        assertEquals(quiz, repeated);
        assertEquals(5, quiz.getAsJsonArray("questions").size());
        Map<String, Integer> correct = Map.of("blinds", 1, "fold", 2, "private", 0, "board", 1,
                "allIn", 2, "refund", 0, "sidePot", 1, "tie", 2, "quit", 0, "topUp", 1);
        List<Integer> answers = new ArrayList<>();
        quiz.getAsJsonArray("questions").forEach(item -> {
            JsonObject question = item.getAsJsonObject();
            assertEquals(java.util.Set.of("id", "choiceIds"), question.keySet());
            assertEquals("[0,1,2]", question.getAsJsonArray("choiceIds").toString());
            answers.add(correct.get(question.get("id").getAsString()));
        });
        String otherId = register("Another Account").get("id").getAsString();
        ok("recovery", "id", otherId);
        reject("claim", "id", otherId, "challengeId", challenge, "answers", answers);
        reject("claim", "id", id, "challengeId", "wrong", "answers", answers);
        reject("claim", "id", id, "challengeId", challenge, "answers", List.of(0));
        JsonObject claim = ok("claim", "id", id, "challengeId", challenge, "answers", answers);
        assertEquals("AWARDED", claim.get("outcome").getAsString());
        JsonObject account = claim.getAsJsonObject("account");
        assertEquals("200", account.get("balance").getAsString());
        assertEquals("RECOVERY_REWARD", account.getAsJsonArray("history").get(0)
                .getAsJsonObject().get("type").getAsString());
        reject("claim", "id", id, "challengeId", challenge, "answers", answers);
        verifyClaimAfterReadFailure(id, correct);
    }

    private void verifyClaimAfterReadFailure(String id, Map<String, Integer> correct)
            throws SQLException {
        JsonObject quiz = ok("recovery", "id", id);
        String challenge = quiz.get("challengeId").getAsString();
        List<Integer> answers = new ArrayList<>();
        quiz.getAsJsonArray("questions").forEach(item -> answers.add(
                correct.get(item.getAsJsonObject().get("id").getAsString())));
        String url = "jdbc:sqlite:" + directory.resolve("profiles.db");
        try (var db = DriverManager.getConnection(url); var statement = db.createStatement()) {
            statement.executeUpdate("UPDATE recovery_claims SET claimed_at='unreadable'");
            reject("claim", "id", id, "challengeId", challenge, "answers", answers);
            statement.executeUpdate("UPDATE recovery_claims SET claimed_at='2026-01-01T00:00:00Z'"
                    + " WHERE claimed_at='unreadable'");
        }
        JsonObject retry = ok("claim", "id", id, "challengeId", challenge, "answers", answers);
        assertEquals("ALREADY_AWARDED", retry.get("outcome").getAsString());
        JsonObject account = retry.getAsJsonObject("account");
        assertEquals("400", account.get("balance").getAsString());
        assertEquals(2, account.getAsJsonArray("history").size());
    }

    @Test
    void chipStringsPreserveIntegersAboveJavascriptSafeRange() throws SQLException {
        String id = register("Deep Stack").get("id").getAsString();
        long chips = 9_007_199_254_740_993L;
        setBalance(id, chips);
        reject("start", "seats", List.of(Map.of("id", id, "buyIn", chips)));
        Map<String, String> seat = Map.of("id", id, "buyIn", "9007199254740993");
        JsonObject game = ok("start", "seats", List.of(seat));
        assertEquals("9007199254740993", game.getAsJsonObject("funds").getAsJsonObject(id)
                .get("tableChips").getAsString());
        assertEquals("10", game.get("smallBlind").getAsString());
        assertEquals("20", game.get("bigBlind").getAsString());
        while (actor(game).get("type").getAsString().equals("BOT")) {
            botJobs.runNext();
            game = ok("state");
        }
        String engine = game.get("engineId").getAsString();
        JsonObject exact = turn(game, "wagerQuote", "engineId", engine,
                "target", "9007199254740993");
        JsonObject quote = exact.getAsJsonObject("quote");
        assertEquals("0", quote.get("remaining").getAsString());
        assertEquals(actor(game).get("stack"), quote.get("cost"));
    }

    @Test
    void stdioContinuesThroughMalformedLineAndExitsAtEof() throws IOException {
        String input = "{\n{\"op\":\"profiles\"}\n";
        StringWriter sink = new StringWriter();
        try (var reader = new BufferedReader(new StringReader(input));
                var writer = new BufferedWriter(sink)) {
            serve(bridge, reader, writer);
        }
        String[] replies = sink.toString().split("\\R");
        assertEquals(2, replies.length);
        assertFalse(parse(replies[0]).get("ok").getAsBoolean());
        assertTrue(parse(replies[1]).getAsJsonArray("data").isEmpty());
    }

    @Test
    void failedAutomaticPaymentStaysFrozenUntilAnExplicitRetry() throws SQLException {
        JsonObject game = fullTable();
        for (int fold = 0; fold < 5; fold++) {
            game = humanAction(game, "FOLD");
        }
        assertEquals("SETTLEMENT_PENDING", game.get("lifecycle").getAsString());
        assertEquals(1, payments.size());

        executeSql("CREATE TRIGGER reject_hand BEFORE INSERT ON settled_hands "
                + "BEGIN SELECT RAISE(ABORT, 'test save failure'); END");
        payments.removeFirst().run();
        JsonObject failed = ok("state");
        assertEquals("SETTLEMENT_FAILED", failed.get("lifecycle").getAsString());
        assertFalse(failed.get("paid").getAsBoolean());
        assertTrue(turn(failed, "history").getAsJsonArray("hands").isEmpty());
        assertEquals(failed, ok("state"));
        assertTrue(payments.isEmpty());
        rejectTurn(failed, "next");

        executeSql("DROP TRIGGER reject_hand");
        JsonObject retry = turn(failed, "retrySettlement");
        rejectTurn(retry, "retrySettlement");
        JsonObject paid = completeAutomaticPayment(retry);
        rejectTurn(paid, "retrySettlement");
        JsonObject result = paid.getAsJsonObject("result");
        String winner = result.getAsJsonArray("winners").get(0).getAsString();
        assertEquals("20", result.getAsJsonObject("payouts").get(winner).getAsString());
        assertEquals("10", result.getAsJsonObject("refunds").get(winner).getAsString());
        assertEquals(1, turn(paid, "history").getAsJsonArray("hands").size());
        for (JsonElement seat : paid.getAsJsonArray("players")) {
            String id = seat.getAsJsonObject().get("accountId").getAsString();
            JsonObject overview = ok("overview", "id", id);
            assertEquals(1, overview.getAsJsonArray("history").size());
            assertEquals(1, overview.getAsJsonObject("metrics").get("handsPlayed").getAsInt());
        }
    }

    private void executeSql(String sql) throws SQLException {
        String database = "jdbc:sqlite:" + directory.resolve("profiles.db");
        try (Connection connection = DriverManager.getConnection(database);
                Statement statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        }
    }

    @Test
    void retryAfterAnAmbiguousSqliteCommitPublishesTheOriginalPaymentOnce()
            throws IOException, GeneralSecurityException {
        SqliteProfileRepository database = new SqliteProfileRepository(directory);
        ProfileService profiles = new ProfileService(database);
        DesktopAccounts accounts = new DesktopAccounts(profiles, Instant::now);
        AmbiguousSaveStore ambiguous = new AmbiguousSaveStore(database);
        ArrayDeque<Runnable> completions = new ArrayDeque<>();
        DesktopTable table = new DesktopTable(profiles, ambiguous, accounts,
                botJobs, payments::add, completions::add);
        List<Map<String, String>> seats = new ArrayList<>();
        for (int seat = 0; seat < 6; seat++) {
            DesktopRequest signup = request(Map.of("name", "Seat " + seat, "password", "secret9"));
            String id = (String) accounts.register(signup).get("id");
            seats.add(Map.of("id", id, "buyIn", "400"));
        }
        DesktopRequest opening = request(Map.of("seats", seats));
        Map<String, Object> started = table.start(opening);
        JsonObject game = JSON.toJsonTree(started).getAsJsonObject();
        for (int fold = 0; fold < 5; fold++) {
            String id = actor(game).get("accountId").getAsString();
            DesktopRequest reveal = currentRequest(game, Map.of("id", id));
            table.handle("reveal", reveal);
            DesktopRequest action = currentRequest(game, Map.of("id", id, "action", "FOLD"));
            Map<String, Object> accepted = table.handle("act", action);
            game = JSON.toJsonTree(accepted).getAsJsonObject();
        }
        assertEquals("SETTLEMENT_PENDING", game.get("lifecycle").getAsString());

        payments.removeFirst().run();
        assertFalse((Boolean) table.state().get("paid"));
        completions.removeFirst().run();
        JsonObject failed = JSON.toJsonTree(table.state()).getAsJsonObject();
        assertEquals("SETTLEMENT_FAILED", failed.get("lifecycle").getAsString());
        Set<String> ids = ambiguous.attempts.get(0).getAccounts().keySet();
        Map<String, Long> committedBalances = database.getBalances(ids);

        table.handle("retrySettlement", currentRequest(failed, Map.of()));
        payments.removeFirst().run();
        completions.removeFirst().run();

        assertEquals(2, ambiguous.attempts.size());
        assertSame(ambiguous.attempts.get(0), ambiguous.attempts.get(1));
        JsonObject paid = JSON.toJsonTree(table.state()).getAsJsonObject();
        assertEquals("PAID", paid.get("lifecycle").getAsString());
        long awards = paid.getAsJsonArray("events").asList().stream()
                .filter(event -> event.getAsJsonObject().get("kind").getAsString().equals("AWARD"))
                .count();
        assertEquals(1, awards);
        assertEquals(committedBalances, database.getBalances(ids));
        for (String id : ids) {
            Map<String, Object> overview = accounts.overview(accounts.require(id));
            JsonObject saved = JSON.toJsonTree(overview).getAsJsonObject();
            assertEquals(1, saved.getAsJsonArray("history").size());
            assertEquals(1, saved.getAsJsonObject("metrics").get("handsPlayed").getAsInt());
        }
    }

    private static DesktopRequest currentRequest(JsonObject game, Map<String, ?> fields) {
        JsonObject command = JSON.toJsonTree(fields).getAsJsonObject();
        command.add("handId", game.get("handId"));
        command.add("revision", game.get("revision"));
        return new DesktopRequest(command);
    }

    private static DesktopRequest request(Map<String, ?> fields) {
        return new DesktopRequest(JSON.toJsonTree(fields));
    }

    private static final class AmbiguousSaveStore implements TableAccountStore {
        private final SqliteProfileRepository database;
        private final List<HandCompletion> attempts = new ArrayList<>();

        AmbiguousSaveStore(SqliteProfileRepository database) {
            this.database = database;
        }

        @Override
        public Map<String, Long> getBalances(Set<String> ids) throws IOException {
            return database.getBalances(ids);
        }

        @Override
        public void save(HandCompletion hand) throws IOException {
            attempts.add(hand);
            database.save(hand);
            if (attempts.size() == 1) {
                throw new IOException("Commit succeeded but its acknowledgement was lost.");
            }
        }
    }

    @Test
    void stdioDispatchesCommandsOnOneOwnerSeparateFromTheInputThread() throws IOException {
        List<Thread> commandThreads = new ArrayList<>();
        DesktopBridge desktop = new DesktopBridge(directory, () -> {
            commandThreads.add(Thread.currentThread());
            return Instant.EPOCH;
        }, botJobs, payments::add, Runnable::run);
        String register = "{\"op\":\"register\",\"name\":\"Owner\",\"password\":\"poker123\"}\n";
        StringWriter sink = new StringWriter();

        try (BufferedReader reader = new BufferedReader(new StringReader(register + register));
                BufferedWriter writer = new BufferedWriter(sink)) {
            serve(desktop, reader, writer);
        }

        assertEquals(2, commandThreads.size());
        assertEquals(commandThreads.get(0), commandThreads.get(1));
        assertNotEquals(Thread.currentThread(), commandThreads.get(0));
        assertTrue(sink.toString().lines().map(DesktopBridgeIntegrationTest::parse)
                .allMatch(reply -> reply.get("ok").getAsBoolean()));
    }

    @Test
    void lobbyCountsOnlyConfirmedChairsFromZeroThroughSix() {
        List<Map<String, Object>> seats = new ArrayList<>();
        String visitor = register("Visitor").get("id").getAsString();
        seats.add(Map.of("id", visitor, "seat", 5));
        for (int count = 0; count <= 6; count++) {
            JsonObject plan = ok("lobby", "seats", seats);
            assertEquals(count > 0, plan.get("canStart").getAsBoolean());
            assertEquals(6 - count, plan.get("bots").getAsInt());
            assertEquals(count, plan.getAsJsonArray("seats").size());
            if (count == 1) {
                var only = plan.getAsJsonArray("seats").get(0).getAsJsonObject();
                assertEquals(0, only.get("seat").getAsInt());
                assertNotEquals(visitor, only.get("id").getAsString());
                assertEquals("400", only.get("buyIn").getAsString());
            }
            if (count == 5) {
                seats.set(0, Map.of("id", visitor, "seat", 5, "buyIn", "400"));
            } else if (count < 5) {
                String id = register("Seat " + count).get("id").getAsString();
                seats.add(Map.of("id", id, "seat", count, "buyIn", "400"));
            }
        }
        assertEquals("2000", ok("overview", "id", visitor).get("balance").getAsString());
    }

    @Test
    void previewOmitsDraftsWhileStartValidatesEveryEntryInOrder() {
        String ready = register("Ready").get("id").getAsString();
        List<Map<String, Object>> seats = List.of(
                Map.of("seat", 6),
                Map.of("id", ready, "buyIn", "400"));

        JsonArray funded = ok("lobby", "seats", seats).getAsJsonArray("seats");
        assertEquals(1, funded.size());
        JsonObject confirmed = funded.get(0).getAsJsonObject();
        assertEquals(ready, confirmed.get("id").getAsString());
        assertEquals(0, confirmed.get("seat").getAsInt());
        assertError("Invalid or missing field: id.", call("start", "seats", seats));

        List<Object> malformedSeats = List.of(Map.of("id", "unknown", "buyIn", "400"), 7);
        assertError("Sign in to this account first.", call("lobby", "seats", malformedSeats));
        assertError("Sign in to this account first.", call("start", "seats", malformedSeats));
    }

    @Test
    void lobbyQuotesWholeChipsAgainstTheSignedInAccountsCurrentBalance() throws SQLException {
        String id = register("Buyer").get("id").getAsString();
        setBalance(id, 500);
        for (String amount : List.of("399", "501", "-400", "400.1", "1e3", "+401")) {
            reject("buyInQuote", "id", id, "buyIn", amount);
            reject("lobby", "seats", List.of(Map.of("id", id, "buyIn", amount)));
        }
        for (String amount : List.of("400", "500")) {
            var quote = ok("buyInQuote", "id", id, "buyIn", amount);
            assertEquals(amount, quote.get("buyIn").getAsString());
        }
        assertEquals("500", ok("buyInQuote", "id", id, "buyIn", "").get("buyIn").getAsString());
        setBalance(id, 399);
        reject("buyInQuote", "id", id, "buyIn", "");
        setBalance(id, 9007199254740993L);
        var large = ok("buyInQuote", "id", id, "buyIn", "9007199254740993");
        assertEquals("9007199254740993", large.get("buyIn").getAsString());
        ok("logout", "id", id);
        reject("buyInQuote", "id", id, "buyIn", "400");
    }

    private void setBalance(String id, long chips) throws SQLException {
        String url = "jdbc:sqlite:" + directory.resolve("profiles.db");
        try (var connection = DriverManager.getConnection(url);
                var update = connection.prepareStatement(
                        "UPDATE profiles SET chip_balance=? WHERE id=?")) {
            update.setLong(1, chips);
            update.setString(2, id);
            assertEquals(1, update.executeUpdate());
        }
    }

    @Test
    void immediateShowingNeverRestoresAFoldedClaimAndAllInsExposeBeforeTheFlop() {
        JsonObject game = fullTable(true);
        String folded = actor(game).get("id").getAsString();
        String account = actor(game).get("accountId").getAsString();
        game = humanAction(game, "FOLD");
        turn(game, "switchOwner", "id", account, "password", "poker123");
        game = turn(game, "disclose", "id", account, "choice", "SHOW");
        assertEquals(2, game.getAsJsonObject("shown").getAsJsonArray(folded).size());
        game = humanAction(game, "RAISE", "target", "400");
        assertEquals(1, game.getAsJsonObject("shown").size());
        game = humanAction(game, "CALL");
        assertEquals(1, game.getAsJsonObject("shown").size());
        game = humanAction(game, "FOLD");
        game = humanAction(game, "FOLD");
        String closingSeat = actor(game).get("id").getAsString();
        game = humanAction(game, "FOLD", "showFold", true);
        assertTrue(game.getAsJsonObject("runout").getAsJsonObject("shown").has(closingSeat));
        assertEquals(4, game.getAsJsonObject("shown").size());
        assertFalse(game.has("showActor"));
        game = completeAutomaticPayment(game);
        assertEquals(0, game.getAsJsonObject("result").getAsJsonObject("payouts")
                .get(folded).getAsInt());
        JsonArray events = turn(game, "history").getAsJsonArray("hands").get(0)
                .getAsJsonObject().getAsJsonArray("events");
        int tabled = 0;
        int deals = 0;
        for (var item : events) {
            String kind = item.getAsJsonObject().get("kind").getAsString();
            if (kind.equals("SHOWDOWN_REVEALED")) {
                tabled++;
            }
            if (kind.equals("DEAL")) {
                assertEquals(2, tabled);
                deals++;
            }
        }
        assertEquals(3, deals);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void riverOrderAndLastLiveUnshownClaim(boolean aggressive) {
        JsonObject game = fullTable();
        while (!game.get("phase").getAsString().equals("RIVER")) {
            game = passive(game);
        }
        String first = actor(game).get("id").getAsString();
        game = humanAction(game, "CHECK");
        if (aggressive) {
            game = humanAction(game, "BET", "target", "20");
            first = actor(game).get("id").getAsString();
            game = humanAction(game, "RAISE", "target", "40");
        }
        while (!game.has("showActor")) {
            game = passive(game);
        }
        assertEquals(first, game.get("showActor").getAsString());
        assertFalse(game.get("result").isJsonObject());
        rejectTurn(game, "retrySettlement");
        int mucked = 0;
        while (game.has("showActor")) {
            String player = game.get("showActor").getAsString();
            var seats = game.getAsJsonArray("players");
            String account = seats.asList().stream().map(value -> value.getAsJsonObject())
                    .filter(seat -> seat.get("id").getAsString().equals(player)).findFirst()
                    .orElseThrow().get("accountId").getAsString();
            turn(game, "handoff", "id", account);
            game = turn(game, "disclose", "id", account, "choice", "MUCK");
            mucked++;
        }
        assertEquals(5, mucked);
        assertTrue(game.getAsJsonObject("shown").isEmpty());
        assertTrue(game.getAsJsonObject("result").get("uncontested").getAsBoolean());
        game = completeAutomaticPayment(game);
        assertTrue(game.getAsJsonObject("shown").isEmpty());
        JsonObject next = turn(game, "next");
        assertEquals(1, turn(next, "history").getAsJsonArray("hands").size());
    }

    private JsonObject passive(JsonObject game) {
        String action = game.getAsJsonObject("legal").get("call").getAsLong() == 0
                ? "CHECK" : "CALL";
        return humanAction(game, action);
    }

    private JsonObject fullTable() {
        return fullTable(false);
    }

    private JsonObject fullTable(boolean immediate) {
        List<Map<String, String>> seats = new ArrayList<>();
        for (int seat = 0; seat < 6; seat++) {
            String id = register("Seat " + seat).get("id").getAsString();
            seats.add(Map.of("id", id, "buyIn", "400"));
        }
        return ok("start", "seats", seats, "immediateFold", immediate, "manualShowdown", true);
    }

    private JsonObject register(String name) {
        return ok("register", "name", name, "password", "poker123");
    }

    private static JsonObject actor(JsonObject game) {
        return game.getAsJsonArray("players").get(game.get("actor").getAsInt()).getAsJsonObject();
    }

    private JsonObject turn(JsonObject game, String op, Object... args) {
        if (op.equals("act")) {
            ok("reveal", turnArgs(game, new Object[]{"id", actor(game).get("accountId")}));
        }
        return ok(op, turnArgs(game, args));
    }

    private void rejectTurn(JsonObject game, String op, Object... args) {
        reject(op, turnArgs(game, args));
    }

    private static Object[] turnArgs(JsonObject game, Object[] args) {
        List<Object> values = new ArrayList<>(List.of(args));
        values.addAll(List.of("handId", game.get("handId"), "revision", game.get("revision")));
        return values.toArray();
    }

    private void reject(String op, Object... args) {
        assertFalse(call(op, args).get("ok").getAsBoolean(), op);
    }

    private static void assertError(String message, JsonObject response) {
        assertFalse(response.get("ok").getAsBoolean());
        assertEquals(message, response.get("error").getAsString());
    }

    private JsonObject ok(String op, Object... args) {
        JsonObject response = call(op, args);
        assertTrue(response.get("ok").getAsBoolean(), response::toString);
        return response.getAsJsonObject("data");
    }

    private JsonObject call(String op, Object... args) {
        JsonObject request = new JsonObject();
        request.addProperty("op", op);
        for (int i = 0; i < args.length; i += 2) {
            request.add((String) args[i], JSON.toJsonTree(args[i + 1]));
        }
        return parse(bridge.respond(request.toString()));
    }

    private static JsonObject parse(String json) {
        return JsonParser.parseString(json).getAsJsonObject();
    }

    private JsonObject completeAutomaticPayment(JsonObject game) {
        assertEquals("SETTLEMENT_PENDING", game.get("lifecycle").getAsString());
        assertFalse(game.get("paid").getAsBoolean());
        payments.removeFirst().run();
        assertTrue(payments.isEmpty());

        JsonObject paid = ok("state");
        assertEquals("PAID", paid.get("lifecycle").getAsString());
        assertTrue(paid.get("paid").getAsBoolean());
        return paid;
    }

    private static void serve(DesktopBridge desktop, BufferedReader reader, BufferedWriter writer)
            throws IOException {
        ExecutorService owner = Executors.newSingleThreadExecutor();
        try {
            DesktopMain.serve(desktop, reader, writer, owner);
        } finally {
            owner.shutdownNow();
        }
    }

    private static final class BotJobs implements BotScheduler {
        private final ArrayDeque<Runnable> jobs = new ArrayDeque<>();
        private Optional<ActionType> scriptedAction = Optional.empty();
        private boolean failing;

        @Override
        public void start(BotTurn turn, Consumer<ActionRequest> accepted,
                Consumer<BotFailure> failed) {
            ActionType passive = turn.getLegalActions().getActions().contains(ActionType.CHECK)
                    ? ActionType.CHECK : ActionType.CALL;
            String id = turn.getView().getViewerId();
            jobs.add(() -> {
                if (failing) {
                    failing = false;
                    failed.accept(BotFailure.FAILED);
                } else {
                    ActionType choice = scriptedAction.orElse(passive);
                    accepted.accept(new ActionRequest(id, choice));
                }
            });
        }

        void chooseFold() {
            scriptedAction = Optional.of(ActionType.FOLD);
        }

        void runNext() {
            jobs.removeFirst().run();
        }

        void failNext() {
            failing = true;
            runNext();
        }

        boolean isIdle() {
            return jobs.isEmpty();
        }

        @Override
        public void cancel() {
            jobs.clear();
        }

        @Override
        public void close() {
            cancel();
        }
    }
}
