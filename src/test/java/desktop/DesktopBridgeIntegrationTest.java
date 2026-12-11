package desktop;

import persistence.SqlFixture;
import application.AuthenticatedProfile;
import application.BotFixtures;
import application.SetupSession;
import application.SetupView;
import application.BotFailure;
import application.BotScheduler;
import application.BotTurn;
import application.HandCompletion;
import application.ProfileService;
import application.PasswordHasher;
import application.RecoveryClaim;
import application.RecoveryOutcome;
import domain.model.PasswordHash;
import application.TableAccountStore;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import domain.model.ActionRequest;
import domain.model.ActionType;
import domain.model.Card;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import security.Pbkdf2PasswordHasher;
import persistence.SqliteProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("integration")
class DesktopBridgeIntegrationTest {
    private static final Gson JSON = new Gson();
    @TempDir Path directory;
    private DesktopBridge bridge;
    private final BotJobs botJobs = new BotJobs();
    private final ArrayDeque<Runnable> payments = new ArrayDeque<>();

    @BeforeEach
    void connect() {
        bridge = controllerBridge(Instant::now);
    }

    private DesktopBridge controllerBridge(Supplier<Instant> now) {
        SqliteProfileRepository store = new SqliteProfileRepository(directory);
        return new DesktopBridge(store, controllerProfiles(store), now, botJobs,
                payments::add, Runnable::run);
    }

    static ProfileService controllerProfiles(SqliteProfileRepository store) {
        Pbkdf2PasswordHasher hasher = new Pbkdf2PasswordHasher(new SecureRandom()::nextBytes,
                DesktopBridgeIntegrationTest::deriveWithOneIteration);
        return new ProfileService(store, hasher, () -> UUID.randomUUID().toString());
    }

    private static byte[] deriveWithOneIteration(PBEKeySpec configured)
            throws GeneralSecurityException {
        char[] password = configured.getPassword();
        PBEKeySpec fast = new PBEKeySpec(password, configured.getSalt(), 1,
                configured.getKeyLength());
        Arrays.fill(password, (char) 0);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(fast).getEncoded();
        } finally {
            fast.clearPassword();
        }
    }

    private void connectWithProductionCredentials() {
        bridge = DesktopBridge.open(directory, Instant::now, botJobs, payments::add, Runnable::run);
    }

    @Test
    void identityIsPublicButAccountDataRequiresPasswordAfterLogoutOrRestart() {
        connectWithProductionCredentials();
        String name = "庄家 \"North\"";
        JsonObject account = register(name);
        String id = account.get("accountId").getAsString();
        assertEquals("2000", account.get("balance").getAsString());
        assertTrue(account.getAsJsonArray("history").isEmpty());
        assertEquals(0, account.getAsJsonObject("metrics").get("handsPlayed").getAsLong());
        JsonObject identity = call("profiles").getAsJsonArray("data").get(0).getAsJsonObject();
        assertEquals(2, identity.size());
        assertEquals(name, identity.get("name").getAsString());
        JsonObject oldChallenge = ok("recovery", "accountId", id);
        ok("logout", "accountId", id);
        reject("overview", "accountId", id);
        assertEquals("AUTH_REQUIRED", call("logout", "accountId", id).get("code").getAsString());
        assertError("The account or password is incorrect.",
                call("login", "accountId", id, "password", "wrong-password"));
        ok("login", "accountId", id, "password", "poker123");
        assertError("Choose the current challenge.", call("claim", "accountId", id,
                "challengeId", oldChallenge.get("challengeId"),
                "answers", correctAnswers(oldChallenge)));
        connectWithProductionCredentials();
        reject("overview", "accountId", id);
        JsonObject signedIn = ok("login", "accountId", id, "password", "poker123");
        assertEquals(name, signedIn.get("name").getAsString());
    }

    @Test
    void credentialBuffersAreClearedAfterRegistrationAndRejectedLogin() {
        AtomicReference<char[]> observed = new AtomicReference<>();
        ObservedPasswordHasher observer = new ObservedPasswordHasher(observed::set);
        SqliteProfileRepository store = new SqliteProfileRepository(directory);
        ProfileService profiles = new ProfileService(store, observer, () -> "buffer-test");
        bridge = new DesktopBridge(store, profiles, Instant::now, botJobs, payments::add,
                Runnable::run);
        String id = register("Buffer test").get("accountId").getAsString();
        assertArrayEquals(new char["poker123".length()], observed.get());
        assertError("The account or password is incorrect.",
                call("login", "accountId", id, "password", "other-secret"));
        assertArrayEquals(new char["other-secret".length()], observed.get());
    }

    @Test
    void unexpectedSessionClockFailureReturnsOnlyThePublicError() {
        bridge = controllerBridge(() -> {
            throw new java.time.DateTimeException("internal clock detail");
        });
        assertError("Could not complete the desktop operation.",
                call("register", "name", "Clock test", "password", "poker123"));
        assertEquals(1, call("profiles").getAsJsonArray("data").size());
    }

    @Test
    void registrationAndLoginValidateThePasswordFieldBeforeTheIdentityField() {
        assertError("Invalid or missing field: password.", call("register"));
        assertError("Invalid or missing field: password.", call("login"));
        assertError("Invalid or missing field: name.", call("register", "password", "poker123"));
        assertError("Invalid or missing field: accountId.", call("login", "password", "poker123"));
        assertTrue(call("profiles").getAsJsonArray("data").isEmpty());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {0, 1, 2, 3, 4, 5})
    void soloOwnerCanInspectOnlyTheirSelectedSeatWithoutAnotherPassword(int seat) {
        String owner = register("Solo").get("accountId").getAsString();
        String outsider = register("Visitor").get("accountId").getAsString();
        Map<String, Object> selection = Map.of("accountId", owner, "buyIn", "500", "seat", seat);
        reject("start", "seats", List.of(selection, selection));
        JsonObject game = ok("start", "seats", List.of(selection));
        JsonArray seats = game.getAsJsonArray("players");
        assertEquals(owner, seats.get(seat).getAsJsonObject().get("accountId").getAsString());
        assertEquals(5, seats.asList().stream().map(value -> value.getAsJsonObject())
                .filter(player -> "BOT".equals(player.get("type").getAsString())).count());
        assertEquals(2, turn(game, "inspect", "accountId", owner).getAsJsonArray("cards").size());
        rejectTurn(game, "inspect", "accountId", outsider);
        reject("start", "seats", List.of(selection));
        assertTrue(game.getAsJsonObject("shown").isEmpty());
        assertEquals(3, game.getAsJsonArray("events").size());
    }

    @Test
    void selectedSeatsBindAccountsIrrespectiveOfJoinOrderAndRejectConflicts() {
        String first = register("First").get("accountId").getAsString();
        String second = register("Second").get("accountId").getAsString();
        Map<String, Object> seatFive = Map.of("accountId", first, "buyIn", "400", "seat", 5);
        for (int invalid : List.of(-1, 5, 6)) {
            assertError("Choose a different available seat.", call("lobby", "seats", List.of(
                    seatFive, Map.of("accountId", second, "buyIn", "600", "seat", invalid))));
            reject("start", "seats", List.of(seatFive,
                    Map.of("accountId", second, "buyIn", "600", "seat", invalid)));
        }
        JsonObject game = ok("start", "seats", List.of(seatFive,
                Map.of("accountId", second, "buyIn", "600", "seat", 2)));
        JsonArray seats = game.getAsJsonArray("players");
        assertEquals(first, seats.get(5).getAsJsonObject().get("accountId").getAsString());
        assertEquals(second, seats.get(2).getAsJsonObject().get("accountId").getAsString());
        rejectTurn(game, "inspect", "accountId", first);
        rejectTurn(game, "inspect", "accountId", second);
    }

    @Test
    void idleSeatExpiresAtThirtyMinutesAndOnlyItsOwnerCanResumeIt() {
        AtomicReference<Instant> time = new AtomicReference<>(Instant.EPOCH);
        bridge = controllerBridge(time::get);
        String owner = register("Sage").get("accountId").getAsString();
        JsonObject game = ok("start", "seats", List.of(Map.of("accountId", owner, "buyIn", "400")));
        time.set(time.get().plusSeconds(1799));
        JsonObject privateRead = turn(game, "inspect", "accountId", owner);
        time.set(time.get().plusSeconds(1800));
        JsonObject expired = call("inspect", turnArgs(game, new Object[]{"accountId", owner}));
        assertFalse(expired.get("ok").getAsBoolean());
        assertTrue(expired.has("code"));
        assertEquals("AUTH_REQUIRED", expired.get("code").getAsString());
        rejectTurn(game, "switchOwner", "accountId", owner, "password", "incorrect");
        assertFalse(ok("state").has("privateOwner"));
        assertTrue(ok("state").getAsJsonObject("shown").isEmpty());
        turn(game, "switchOwner", "accountId", owner, "password", "poker123");
        assertEquals(privateRead, turn(game, "inspect", "accountId", owner));
    }

    @Test
    void defaultRiverTablesLiveHandsAndPaysOnlyOnce() {
        List<Map<String, String>> seats = new ArrayList<>();
        for (int seat = 0; seat < 6; seat++) {
            JsonObject registered = register("River " + seat);
            String accountId = registered.get("accountId").getAsString();
            seats.add(Map.of("accountId", accountId, "buyIn", "400"));
        }
        JsonObject game = ok("start", "seats", seats);
        String folder = actor(game).get("playerId").getAsString();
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
        for (JsonElement winner : paid.getAsJsonObject("result").getAsJsonArray("winners")) {
            assertEquals(5, paid.getAsJsonObject("winningCards")
                    .getAsJsonArray(winner.getAsString()).size());
        }
    }

    @Test
    void malformedInputReturnsOneSanitizedResponseAndKeepsProcessing() {
        assertError("A request is required.", parse(bridge.respond("   ")));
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
    void privateReplyUsesTheActingSeatsCardsAndImmediatelyConcealsTheSession()
            throws IOException, GeneralSecurityException {
        SqliteProfileRepository database = new SqliteProfileRepository(directory);
        ProfileService profiles = controllerProfiles(database);
        DesktopAccounts accounts = new DesktopAccounts(profiles, Instant::now);
        SetupSession session = BotFixtures.seededTableSession();
        DesktopTable table = new DesktopTable(session, profiles, database, accounts,
                botJobs, payments::add, Runnable::run);
        Map<String, Object> started = table.start(sixHumanSeats(accounts));
        JsonObject game = JSON.toJsonTree(started).getAsJsonObject();
        JsonObject actor = actor(game);
        String playerId = actor.get("playerId").getAsString();
        String accountId = actor.get("accountId").getAsString();
        JsonArray players = game.getAsJsonArray("players");
        int otherSeat = (game.get("actor").getAsInt() + 1) % players.size();
        String previousViewer = players.get(otherSeat).getAsJsonObject().get("playerId")
                .getAsString();
        session.selectViewer(previousViewer);
        List<Card> expectedCards = session.currentReview().ownerCards(playerId);

        DesktopRequest reveal = currentRequest(game, Map.of("accountId", accountId));
        Map<String, Object> reply = table.handle("reveal", reveal);

        assertTrue(session.getView().orElseThrow().getHoleCards().isEmpty());
        assertEquals(JSON.toJsonTree(expectedCards), JSON.toJsonTree(reply.get("cards")));
        JsonObject publicGame = JSON.toJsonTree(reply.get("game")).getAsJsonObject();
        assertFalse(publicGame.has("cards"));
        assertFalse(publicGame.has("hole"));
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
        reject("logout", "accountId", id);
        reject("start", "seats", List.of(Map.of("accountId", id, "buyIn", "400")));
        rejectTurn(game, "reveal", "accountId", other);
        JsonObject shown = turn(game, "reveal", "accountId", id);
        assertEquals(2, shown.getAsJsonArray("cards").size());
        assertEquals(id, shown.getAsJsonObject("game").get("privateOwner").getAsString());
        assertTrue(shown.has("validForMillis"));
        assertEquals(1_800_000, shown.get("validForMillis").getAsLong());
        assertEquals(2, shown.getAsJsonArray("cards").get(0).getAsJsonObject().size());
        assertFalse(ok("state").has("hole"));
        assertFalse(ok("state").has("cards"));
        JsonObject concealed = ok("hide");
        assertFalse(concealed.has("hole"));
        assertFalse(concealed.has("cards"));
        assertFalse(concealed.has("privateOwner"));
        rejectTurn(game, "act", "accountId", other, "action", "FOLD");
        assertEquals("", game.get("lastAction").getAsString());
        JsonObject raised = turn(game, "act", "accountId", id, "action", "RAISE", "target", "300");
        JsonObject last = raised.getAsJsonObject("lastAction");
        assertEquals(actor.get("name"), last.get("name"));
        assertEquals("RAISE", last.get("action").getAsString());
        assertEquals("300", last.get("amount").getAsString());
        assertEquals("300", last.get("target").getAsString());
        JsonObject shortRaise = raised.getAsJsonObject("legal");
        assertEquals("400", shortRaise.get("min").getAsString());
        assertEquals("400", shortRaise.get("max").getAsString());
        String nextId = actor(raised).get("accountId").getAsString();
        JsonObject allIn = turn(raised, "act", "accountId", nextId,
                "action", "RAISE", "target", "400");
        assertTrue(allIn.getAsJsonObject("lastAction").get("allIn").getAsBoolean());
        rejectTurn(game, "act", "accountId", id, "action", "FOLD");
        rejectTurn(game, "reveal", "accountId", id);
        assertFalse(ok("state").has("hole"));
        assertFalse(ok("state").has("cards"));
    }

    @Test
    void foldedOwnerCanInspectPrivatelyAndDeferShowingUntilTheHandEnds() {
        JsonObject game = fullTable();
        JsonObject folder = actor(game);
        String id = folder.get("accountId").getAsString();
        String player = folder.get("playerId").getAsString();
        game = humanAction(game, "FOLD");
        String next = actor(game).get("accountId").getAsString();
        rejectTurn(game, "inspect", "accountId", id);
        rejectTurn(game, "inspect", "accountId", next);
        rejectTurn(game, "switchOwner", "accountId", next, "password", "incorrect");
        turn(game, "switchOwner", "accountId", id, "password", "poker123");
        JsonArray own = turn(game, "inspect", "accountId", id)
                .getAsJsonArray("cards");
        assertEquals(2, own.size());
        game = turn(game, "disclose", "accountId", id, "choice", "SHOW");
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
        assertEquals(player, disclosed.get("playerId").getAsString());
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
        String first = actor(game).get("playerId").getAsString();
        game = humanAction(game, "CALL");
        String second = actor(game).get("playerId").getAsString();
        game = humanAction(game, "RAISE", "target", "40");
        assertEquals("CALL", game.getAsJsonObject("streetActions").get(first).getAsString());
        assertEquals("RAISE", game.getAsJsonObject("streetActions").get(second).getAsString());
        while (!actor(game).get("playerId").getAsString().equals(first)) {
            game = humanAction(game, "CALL");
        }
        game = humanAction(game, "CALL");
        assertEquals("FLOP", game.get("phase").getAsString());
        assertTrue(game.getAsJsonObject("streetActions").isEmpty());
        String bettor = actor(game).get("playerId").getAsString();
        game = humanAction(game, "BET", "target", "20");
        assertEquals("BET", ok("state").getAsJsonObject("streetActions").get(bettor).getAsString());
        game = humanAction(game, "CALL");
        assertEquals("BET", game.getAsJsonObject("streetActions").get(bettor).getAsString());
        game = humanAction(game, "RAISE", "target", "60");
        while (!actor(game).get("playerId").getAsString().equals(bettor)) {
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

    @Test
    void aBustedSeatExplainsRecoveryThenTopUpAndClearsTheReasonWhenFunded()
            throws IOException, GeneralSecurityException, SQLException {
        SqliteProfileRepository database = new SqliteProfileRepository(directory);
        ProfileService profiles = controllerProfiles(database);
        DesktopAccounts accounts = new DesktopAccounts(profiles, Instant::now);
        DesktopRequest signup = request(Map.of("name", "Robin", "password", "secret9"));
        String id = (String) accounts.register(signup).get("accountId");
        setBalance(id, 1000);
        AuthenticatedProfile human = accounts.require(id);
        SetupSession session = BotFixtures.seededTableSession();
        session.startSeatedTable(profiles, Map.of(0, human), database, Map.of(id, 1000L));
        while (session.getResult().isEmpty()) {
            SetupView view = session.getView().orElseThrow();
            int seat = view.getCurrentActorSeat();
            String actor = view.getPlayers().get(seat).getId();
            if (seat == 0) {
                session.submitAction(new ActionRequest(actor, ActionType.RAISE, 1000));
            } else {
                ActionType passive = session.getAvailableActions().contains(ActionType.CHECK)
                        ? ActionType.CHECK : ActionType.CALL;
                session.submitAction(new ActionRequest(actor, passive));
            }
        }
        session.settleHand();

        assertTrue(session.getTableFunds().get(id).needsRecovery());
        assertEquals("fundNextHand", continuation(session, accounts).get("continuationReason"));
        session.applyRecoveredBalance(id, 400);
        assertTrue(session.getTableFunds().get(id).needsTopUp());
        assertEquals("fundNextHand", continuation(session, accounts).get("continuationReason"));

        session.addTableChips(id, 400);
        Map<String, Object> funded = continuation(session, accounts);
        assertEquals(true, funded.get("canNext"));
        assertFalse(funded.containsKey("continuationReason"));
        session.endTable();
        assertEquals("cannotNext", continuation(session, accounts).get("continuationReason"));
    }

    private static Map<String, Object> continuation(SetupSession session,
            DesktopAccounts accounts) {
        DesktopSnapshot snapshot = new DesktopSnapshot(session, accounts);
        return snapshot.render(1, 1, true);
    }

    @Test
    void oddOpeningPotRoundsEachFractionDownInWholeChips() {
        JsonObject game = fullTable();
        for (int fold = 0; fold < 3; fold++) {
            game = humanAction(game, "FOLD");
        }
        game = humanAction(game, "RAISE", "target", "51");
        game = humanAction(game, "CALL");
        game = humanAction(game, "CALL");

        assertEquals("FLOP", game.get("phase").getAsString());
        assertEquals("153", game.get("pot").getAsString());
        JsonObject legal = game.getAsJsonObject("legal");
        assertEquals(4, legal.getAsJsonArray("presets").size());
        assertPreset(legal, 0, "halfPot", "76");
        assertPreset(legal, 1, "threeQuarterPot", "114");
        assertPreset(legal, 2, "fullPot", "153");
        assertPreset(legal, 3, "ALL_IN", "349");
    }

    @Test
    void oversizedPotPresetsAreOmittedAndAShortAllInAppearsOnlyOnce() {
        JsonObject game = humanAction(fullTable(), "RAISE", "target", "160");
        JsonObject legal = game.getAsJsonObject("legal");
        assertEquals(2, legal.getAsJsonArray("presets").size());
        assertPreset(legal, 0, "halfPot", "335");
        assertPreset(legal, 1, "ALL_IN", "400");

        game = humanAction(game, "RAISE", "target", "390");
        legal = game.getAsJsonObject("legal");
        assertEquals("400", legal.get("min").getAsString());
        assertEquals(1, legal.getAsJsonArray("presets").size());
        assertPreset(legal, 0, "ALL_IN", "400");
    }

    @Test
    void aOneChipBigBlindOmitsOnlyTheBelowMinimumPotFraction() {
        JsonObject game = humanAction(fullTable(), "RAISE", "target", "399");
        game = humanAction(game, "RAISE", "target", "400");
        for (int fold = 0; fold < 5; fold++) {
            game = humanAction(game, "FOLD");
        }

        JsonObject paid = completeAutomaticPayment(game);
        JsonObject next = turn(paid, "next");
        JsonObject legal = next.getAsJsonObject("legal");

        assertEquals("11", next.get("pot").getAsString());
        assertEquals("40", legal.get("min").getAsString());
        assertEquals(3, legal.getAsJsonArray("presets").size());
        assertPreset(legal, 0, "threeQuarterPot", "43");
        assertPreset(legal, 1, "fullPot", "51");
        assertPreset(legal, 2, "ALL_IN", "829");
    }

    private static void assertPreset(JsonObject legal, int index, String label, String target) {
        JsonObject preset = legal.getAsJsonArray("presets").get(index).getAsJsonObject();
        assertEquals(label, preset.get("label").getAsString());
        assertEquals(target, preset.get("target").getAsString());
    }

    @Test
    void unchangedStateReadsDoNotRenewAuthenticationOrRevealCards() {
        AtomicReference<Instant> time = new AtomicReference<>(Instant.EPOCH);
        bridge = controllerBridge(time::get);
        String id = register("Observer").get("accountId").getAsString();
        JsonObject game = ok("start", "seats", List.of(Map.of("accountId", id, "buyIn", "400")));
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
        assertFalse(expired.has("hole"));
        assertFalse(expired.has("cards"));
        assertTrue(expired.get("sequence").getAsLong() > sequence);
        rejectTurn(game, "inspect", "accountId", id);
    }

    private JsonObject humanAction(JsonObject game, String action, Object... fields) {
        String id = actor(game).get("accountId").getAsString();
        List<Object> args = new ArrayList<>(List.of("accountId", id, "action", action));
        args.addAll(List.of(fields));
        return turn(game, "act", args.toArray());
    }

    @Test
    void settledLedgerPersistsTopUpsDoNotChangeHandAndNextHandGetsANewId() {
        JsonObject game = fullTable();
        String original = game.get("handId").getAsString();
        JsonObject openingStacks = openingStacks(game);
        assertEquals(6, openingStacks.size());
        for (JsonElement stack : openingStacks.asMap().values()) {
            assertEquals("400", stack.getAsString());
        }
        rejectTurn(game, "end");
        rejectTurn(game, "next");
        for (int fold = 0; fold < 5; fold++) {
            String id = actor(game).get("accountId").getAsString();
            game = turn(game, "act", "accountId", id, "action", "FOLD");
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
        assertEquals(openingStacks, winner.getAsJsonObject("before"));
        long total = 0;
        for (JsonElement item : paid.getAsJsonArray("players")) {
            JsonObject seat = item.getAsJsonObject();
            String id = seat.get("accountId").getAsString();
            JsonObject details = ok("overview", "accountId", id);
            total += details.get("balance").getAsLong();
            assertEquals(1, details.getAsJsonArray("history").size());
            assertEquals(1, details.getAsJsonObject("metrics").get("handsPlayed").getAsInt());
        }
        assertEquals(12000, total);

        List<JsonObject> seats = paid.getAsJsonArray("players").asList().stream()
                .map(JsonElement::getAsJsonObject).collect(Collectors.toList());
        JsonObject winnerSeat = seats.stream()
                .filter(seat -> winnerId.equals(seat.get("playerId").getAsString()))
                .findFirst().orElseThrow();
        JsonObject fundedSeat = seats.stream()
                .filter(seat -> !winnerId.equals(seat.get("playerId").getAsString()))
                .findFirst().orElseThrow();
        String fundedAccount = fundedSeat.get("accountId").getAsString();
        String departedAccount = winnerSeat.get("accountId").getAsString();
        int replacedSeat = winnerSeat.get("seat").getAsInt();
        JsonObject funded = turn(paid, "topup", "accountId", fundedAccount, "amount", "100");
        assertEquals(winner, funded.getAsJsonObject("result"));
        JsonObject afterDeparture = turn(funded, "quit", "accountId", departedAccount);
        assertEquals(winner, afterDeparture.getAsJsonObject("result"));

        JsonObject next = turn(afterDeparture, "next");
        assertNotEquals(original, next.get("handId").getAsString());
        JsonObject replacement = next.getAsJsonArray("players").get(replacedSeat).getAsJsonObject();
        assertEquals("BOT", replacement.get("type").getAsString());
        JsonObject history = turn(next, "history");
        JsonObject archived = history.getAsJsonArray("hands").get(0).getAsJsonObject();
        assertEquals(original, archived.get("handId").getAsString());
        assertEquals(openingStacks, openingStacks(archived));
        String fundedPlayer = fundedSeat.get("playerId").getAsString();
        long paidStack = winner.getAsJsonObject("after").get(fundedPlayer).getAsLong();
        long nextStack = openingStacks(next).get(fundedPlayer).getAsLong();
        assertEquals(paidStack + 100L, nextStack);
        assertFalse(next.has("hole"));
        assertFalse(next.has("cards"));
    }

    private JsonObject openingStacks(JsonObject hand) {
        JsonObject opening = hand.getAsJsonArray("events").get(0).getAsJsonObject();
        return opening.getAsJsonObject("stacks");
    }

    @Test
    void acceptedHumanWagerStartsTheNextBotWithoutAnotherCommand() {
        String id = register("Human").get("accountId").getAsString();
        JsonObject game = ok("start", "seats", List.of(Map.of("accountId", id, "buyIn", "400")));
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
        assertFalse(finished.has("hole"));
        assertFalse(finished.has("cards"));
    }

    @Test
    void openingTableOptionsLetsAnInFlightBotFinishThenPausesItsSuccessor() {
        String id = register("Human").get("accountId").getAsString();
        JsonObject game = ok("start", "seats", List.of(Map.of("accountId", id, "buyIn", "400")));
        while (actor(game).get("type").getAsString().equals("BOT")) {
            botJobs.runNext();
            game = ok("state");
        }
        JsonObject wagered = humanAction(game, "RAISE", "target", "40");
        JsonObject paused = turn(wagered, "pauseBots");
        assertTrue(paused.get("botsPaused").getAsBoolean());
        assertEquals(wagered.get("revision"), paused.get("revision"));
        assertTrue(paused.get("sequence").getAsLong() > wagered.get("sequence").getAsLong());

        botJobs.runNext();
        assertTrue(botJobs.isIdle());
        JsonObject stopped = ok("state");
        assertEquals(wagered.get("revision").getAsLong() + 1, stopped.get("revision").getAsLong());
        assertTrue(stopped.get("sequence").getAsLong() > paused.get("sequence").getAsLong());
        assertEquals("BOT", actor(stopped).get("type").getAsString());
        assertFalse(turn(stopped, "resumeBots").get("botsPaused").getAsBoolean());
        assertFalse(botJobs.isIdle());
    }

    @Test
    void aNewDealClearsThePreviousHandsPauseAndIgnoresItsLateResume() {
        JsonObject paid = payUncontestedHand();
        JsonObject paused = turn(paid, "pauseBots");
        assertTrue(paused.get("botsPaused").getAsBoolean());

        JsonObject next = turn(paused, "next");
        assertFalse(next.get("botsPaused").getAsBoolean());
        turn(next, "pauseBots");
        JsonObject stale = call("resumeBots", "handId", paid.get("handId"));
        assertEquals("STALE_COMMAND", stale.get("code").getAsString());
        assertTrue(ok("state").get("botsPaused").getAsBoolean());
    }

    @Test
    void nextHandCapabilityExpiresOnAnIdleTableAndReturnsAfterLogin() {
        AtomicReference<Instant> clock = new AtomicReference<>(Instant.EPOCH);
        bridge = controllerBridge(clock::get);
        JsonObject paid = payUncontestedHand();
        assertTrue(paid.get("canNext").getAsBoolean());
        assertFalse(paid.has("continuationReason"));

        clock.set(Instant.EPOCH.plusSeconds(1799));
        ok("state");
        clock.set(Instant.EPOCH.plusSeconds(1800));
        JsonObject expired = ok("state", "engineId", paid.get("engineId"),
                "sequence", paid.get("sequence"));
        assertFalse(expired.get("canNext").getAsBoolean());
        assertEquals("signInToDeal", expired.get("continuationReason").getAsString());
        rejectTurn(expired, "next");

        JsonObject seat = paid.getAsJsonArray("players").get(0).getAsJsonObject();
        ok("login", "accountId", seat.get("accountId"), "password", "poker123");
        assertTrue(ok("state").get("canNext").getAsBoolean());
        assertNotEquals(paid.get("handId"), turn(expired, "next").get("handId"));
    }

    @Test
    void aDepartedAccountCannotAuthorizeTheNextHandForIdleRemainingSeats() {
        AtomicReference<Instant> clock = new AtomicReference<>(Instant.EPOCH);
        bridge = controllerBridge(clock::get);
        JsonObject paid = payUncontestedHand();
        JsonArray seats = paid.getAsJsonArray("players");
        JsonElement leaver = seats.get(0).getAsJsonObject().get("accountId");
        JsonElement remaining = seats.get(1).getAsJsonObject().get("accountId");
        turn(paid, "quit", "accountId", leaver);

        clock.set(Instant.EPOCH.plusSeconds(1800));
        ok("login", "accountId", leaver, "password", "poker123");
        JsonObject blocked = ok("state");
        assertAll(
                () -> assertFalse(blocked.get("canNext").getAsBoolean()),
                () -> assertEquals(JSON.toJsonTree("signInToDeal"),
                        blocked.get("continuationReason")),
                () -> rejectTurn(blocked, "next"));
        assertEquals(paid.get("handId"), ok("state").get("handId"));

        ok("login", "accountId", remaining, "password", "poker123");
        JsonObject ready = ok("state");
        assertTrue(ready.get("canNext").getAsBoolean());
        assertNotEquals(paid.get("handId"), turn(ready, "next").get("handId"));
    }

    private JsonObject payUncontestedHand() {
        JsonObject game = fullTable();
        for (int fold = 0; fold < 5; fold++) {
            game = humanAction(game, "FOLD");
        }
        return completeAutomaticPayment(game);
    }

    @Test
    void failedBotWaitsForAnExplicitRetryWithoutConsumingAnotherJob() {
        String id = register("Observer").get("accountId").getAsString();
        JsonObject game = ok("start", "seats", List.of(Map.of("accountId", id, "buyIn", "400")));
        if (actor(game).get("type").getAsString().equals("HUMAN")) {
            game = humanAction(game, "RAISE", "target", "40");
        }
        JsonObject thinking = game;
        assertTurnError(thinking, "The current bot has not failed.", "retryBot");
        assertEquals(thinking, ok("state"));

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
        String id = register("Human").get("accountId").getAsString();
        reject("start", "seats", List.of(Map.of("accountId", id, "buyIn", "399")));
        reject("start", "seats", List.of(Map.of("accountId", id, "buyIn", "400.5")));
        JsonObject game = ok("start", "seats", List.of(Map.of("accountId", id, "buyIn", "400")));
        int bots = 0;
        while (!game.get("result").isJsonObject()) {
            JsonObject seat = actor(game);
            if (seat.get("type").getAsString().equals("HUMAN")) {
                game = turn(game, "act", "accountId", id, "action", "FOLD");
            } else {
                rejectTurn(game, "reveal", "accountId", id);
                rejectTurn(game, "act", "accountId", id, "action", "CALL");
                botJobs.runNext();
                JsonObject next = ok("state");
                assertFalse(next.has("hole"));
        assertFalse(next.has("cards"));
                JsonObject lastAction = next.getAsJsonObject("lastAction");
                assertEquals(seat.get("playerId"), lastAction.get("playerId"));
                if (next.get("phase").equals(game.get("phase"))) {
                    String botId = seat.get("playerId").getAsString();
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
        JsonObject departed = turn(paid, "quit", "accountId", id);
        assertFalse(departed.get("canNext").getAsBoolean());
        assertEquals("noHumans", departed.get("continuationReason").getAsString());
        assertEquals("0", departed.getAsJsonObject("funds").getAsJsonObject(id)
                .get("tableChips").getAsString());
        rejectTurn(departed, "next");
        JsonObject beforeRestart = ok("overview", "accountId", id);
        turn(departed, "end");
        reject("state");
        ok("logout", "accountId", id);
        connect();
        JsonObject reopened = ok("login", "accountId", id, "password", "poker123");
        assertEquals(beforeRestart.get("balance"), reopened.get("balance"));
        assertEquals(beforeRestart.get("history"), reopened.get("history"));
    }

    @Test
    void restartingAnOpenTableDropsItsReplaysAndPreservesTheAccountLedger() {
        JsonObject paid = payUncontestedHand();
        JsonObject next = turn(paid, "next");
        String id = actor(next).get("accountId").getAsString();
        JsonObject ledger = ok("overview", "accountId", id);
        JsonArray replays = turn(next, "history").getAsJsonArray("hands");
        assertEquals(1, replays.size());
        assertEquals(paid.get("handId"), replays.get(0).getAsJsonObject().get("handId"));

        bridge.close();
        connect();

        assertEquals(new JsonObject(), ok("openTable"));
        JsonObject restored = ok("login", "accountId", id, "password", "poker123");
        assertEquals(ledger.get("history"), restored.get("history"));
        assertEquals(ledger.get("balance"), restored.get("balance"));
        Map<String, String> seat = Map.of("accountId", id, "buyIn", "400");
        JsonObject fresh = ok("start", "seats", List.of(seat));
        assertNotEquals(next.get("engineId"), fresh.get("engineId"));
        assertEquals(fresh, ok("state", "engineId", next.get("engineId"),
                "sequence", fresh.get("sequence")));
        assertTrue(turn(fresh, "history").getAsJsonArray("hands").isEmpty());
    }

    @Test
    void openTableTracksStartAndEndAndRejectsASecondTable() {
        assertEquals(new JsonObject(), ok("openTable"));
        JsonObject paid = payUncontestedHand();
        assertEquals(paid, ok("openTable").getAsJsonObject("game"));
        assertError("End the current table first.", call("lobby", "seats", List.of()));
        assertError("End the current table first.", call("start", "seats", List.of()));
        assertEquals(paid, ok("openTable").getAsJsonObject("game"));
        turn(paid, "end");
        assertEquals(new JsonObject(), ok("openTable"));
    }

    @Test
    void oneAccountCannotOccupyTwoDistinctChairs() {
        String account = register("Two Chairs").get("accountId").getAsString();
        Map<String, Object> first = Map.of("seat", 0, "accountId", account, "buyIn", "400");
        Map<String, Object> second = Map.of("seat", 1, "accountId", account, "buyIn", "400");
        List<Map<String, Object>> duplicates = List.of(first, second);
        assertError("Choose each account only once.", call("lobby", "seats", duplicates));
        assertError("Choose each account only once.", call("start", "seats", duplicates));
        assertEquals(new JsonObject(), ok("openTable"));
        JsonObject game = ok("start", "seats", List.of(second));
        assertEquals(account, game.getAsJsonArray("players").get(1).getAsJsonObject()
                .get("accountId").getAsString());
    }

    @Test
    void unseatedAccountAndUnavailableActionLeaveTheBettingTurnIntact() {
        String visitor = register("Visitor").get("accountId").getAsString();
        JsonObject game = fullTable();
        assertTurnError(game, "Choose a seated human account.", "switchOwner",
                "accountId", visitor, "password", "poker123");
        assertTurnError(game, "Choose a human at this table.", "quit", "accountId", visitor);
        JsonElement current = actor(game).get("accountId");
        turn(game, "reveal", "accountId", current);
        assertTrue(game.getAsJsonObject("legal").get("call").getAsLong() > 0);
        assertTurnError(game, "Choose a legal action.", "act", "accountId", current,
                "action", "CHECK");
        assertEquals(game.get("revision"), ok("state").get("revision"));
        JsonObject accepted = humanAction(game, "CALL");
        assertEquals(game.get("revision").getAsLong() + 1, accepted.get("revision").getAsLong());
        assertEquals("CALL", accepted.getAsJsonObject("lastAction").get("action").getAsString());
    }

    @Test
    void showdownRejectsTheWrongSeatAndAnUnknownChoiceWithoutMovingTheClaim() {
        JsonObject game = fullTable();
        while (!game.has("showActor")) {
            game = passive(game);
        }
        JsonArray seats = game.getAsJsonArray("players");
        JsonElement showActor = game.get("showActor");
        JsonObject claimant = seats.asList().stream().map(JsonElement::getAsJsonObject)
                .filter(seat -> seat.get("playerId").equals(showActor))
                .findFirst().orElseThrow();
        int otherSeat = (claimant.get("seat").getAsInt() + 1) % seats.size();
        JsonElement other = seats.get(otherSeat).getAsJsonObject().get("accountId");
        JsonElement owner = claimant.get("accountId");
        assertTurnError(game, "Wait for this seat's showdown turn.", "handoff", "accountId", other);
        turn(game, "handoff", "accountId", owner);
        assertTurnError(game, "Choose show or muck.", "disclose", "accountId", owner,
                "choice", "FOLD");
        JsonObject unchanged = ok("state");
        assertEquals(game.get("showActor"), unchanged.get("showActor"));
        assertEquals(game.get("shown"), unchanged.get("shown"));
        assertEquals(game.get("revision"), unchanged.get("revision"));
        JsonObject advanced = turn(game, "disclose", "accountId", owner, "choice", "SHOW");
        assertTrue(advanced.getAsJsonObject("shown").has(game.get("showActor").getAsString()));
        assertNotEquals(game.get("showActor"), advanced.get("showActor"));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void seatedRecoveryWaitsForPaymentThenRefreshesTheUncommittedBalance(boolean storedReceipt)
            throws SQLException, IOException {
        List<Map<String, String>> seats = new ArrayList<>();
        for (int seat = 0; seat < 6; seat++) {
            String id = register("Minimum " + seat).get("accountId").getAsString();
            setBalance(id, 400);
            seats.add(Map.of("accountId", id, "buyIn", "400"));
        }
        JsonObject game = ok("start", "seats", seats);
        String id = game.getAsJsonArray("players").asList().stream()
                .map(JsonElement::getAsJsonObject)
                .filter(seat -> seat.get("role").getAsString().equals("SB"))
                .findFirst().orElseThrow().get("accountId").getAsString();
        assertEquals("400", ok("overview", "accountId", id).get("openingBuyIn").getAsString());
        JsonObject quiz = ok("recovery", "accountId", id);
        Object[] claim = {"accountId", id, "challengeId", quiz.get("challengeId"),
                "answers", correctAnswers(quiz)};
        String blocked = "Settle this hand before claiming recovery chips.";
        assertError(blocked, call("claim", claim));
        for (int fold = 0; fold < 5; fold++) {
            game = humanAction(game, "FOLD");
        }
        assertError(blocked, call("claim", claim));
        JsonObject paid = completeAutomaticPayment(game);
        JsonObject before = paid.getAsJsonObject("funds").getAsJsonObject(id);
        assertEquals("390", before.get("balance").getAsString());
        assertEquals("0", before.get("available").getAsString());

        JsonObject wrong = ok("claim", "accountId", id, "challengeId", quiz.get("challengeId"),
                "answers", wrongAnswers(correctAnswers(quiz)));
        assertEquals("WRONG_ANSWERS", wrong.get("outcome").getAsString());
        assertEquals(paid, ok("state"));
        if (storedReceipt) {
            SqliteProfileRepository ledger = new SqliteProfileRepository(directory);
            RecoveryClaim saved = new RecoveryClaim(id, quiz.get("challengeId").getAsString(),
                    ZonedDateTime.now());
            assertEquals(RecoveryOutcome.AWARDED, ledger.grantRecovery(saved));
        }
        JsonObject award = ok("claim", claim);
        String expected = storedReceipt ? "ALREADY_AWARDED" : "AWARDED";
        assertEquals(expected, award.get("outcome").getAsString());
        assertEquals("590", award.getAsJsonObject("account").get("balance").getAsString());
        JsonObject refreshed = ok("state");
        JsonObject after = refreshed.getAsJsonObject("funds").getAsJsonObject(id);
        assertEquals(paid.get("handId"), refreshed.get("handId"));
        assertEquals(paid.get("revision").getAsLong() + 1, refreshed.get("revision").getAsLong());
        assertEquals("590", after.get("balance").getAsString());
        assertEquals("200", after.get("available").getAsString());
        assertEquals(before.get("tableChips"), after.get("tableChips"));
    }

    @Test
    void recoveryProjectsOrderedIdentifiersAndPersistsSingleReward() throws SQLException {
        String id = register("Short Stack").get("accountId").getAsString();
        setBalance(id, 0);
        reject("recovery", "accountId", "unknown");
        JsonObject quiz = ok("recovery", "accountId", id);
        JsonObject repeated = ok("recovery", "accountId", id);
        String challenge = quiz.get("challengeId").getAsString();
        assertEquals(quiz, repeated);
        assertEquals(5, quiz.getAsJsonArray("questions").size());
        quiz.getAsJsonArray("questions").forEach(item -> {
            JsonObject question = item.getAsJsonObject();
            assertEquals(java.util.Set.of("id", "choiceIds"), question.keySet());
            assertEquals("[0,1,2]", question.getAsJsonArray("choiceIds").toString());
        });
        List<Integer> answers = correctAnswers(quiz);
        String otherId = register("Another Account").get("accountId").getAsString();
        ok("recovery", "accountId", otherId);
        reject("claim", "accountId", otherId, "challengeId", challenge, "answers", answers);
        reject("claim", "accountId", id, "challengeId", "wrong", "answers", answers);
        reject("claim", "accountId", id, "challengeId", challenge, "answers", List.of(0));
        assertError("The amount is outside the supported range.", call("claim", "accountId", id,
                "challengeId", challenge, "answers", List.of(2147483648L)));
        List<Integer> wrong = wrongAnswers(answers);
        JsonObject retry = ok("claim", "accountId", id, "challengeId", challenge, "answers", wrong);
        assertEquals("WRONG_ANSWERS", retry.get("outcome").getAsString());
        assertEquals("0", retry.getAsJsonObject("account").get("balance").getAsString());
        assertEquals(quiz, ok("recovery", "accountId", id));
        JsonObject claim = ok("claim", "accountId", id,
                "challengeId", challenge, "answers", answers);
        assertEquals("AWARDED", claim.get("outcome").getAsString());
        JsonObject account = claim.getAsJsonObject("account");
        assertEquals("200", account.get("balance").getAsString());
        assertEquals("RECOVERY_REWARD", account.getAsJsonArray("history").get(0)
                .getAsJsonObject().get("type").getAsString());
        reject("claim", "accountId", id, "challengeId", challenge, "answers", answers);
        verifyClaimAfterReadFailure(id);
    }

    private static List<Integer> wrongAnswers(List<Integer> correct) {
        List<Integer> wrong = new ArrayList<>();
        correct.forEach(answer -> wrong.add((answer + 1) % 3));
        return wrong;
    }

    private static List<Integer> correctAnswers(JsonObject quiz) {
        Map<String, Integer> correct = Map.of("blinds", 1, "fold", 2, "private", 0, "board", 1,
                "allIn", 2, "refund", 0, "sidePot", 1, "tie", 2, "quit", 0, "topUp", 1);
        List<Integer> answers = new ArrayList<>();
        for (JsonElement item : quiz.getAsJsonArray("questions")) {
            String questionId = item.getAsJsonObject().get("id").getAsString();
            Integer answer = correct.get(questionId);
            answers.add(answer);
        }
        return answers;
    }

    private void verifyClaimAfterReadFailure(String id) throws SQLException {
        JsonObject quiz = ok("recovery", "accountId", id);
        String challenge = quiz.get("challengeId").getAsString();
        List<Integer> answers = correctAnswers(quiz);
        String url = "jdbc:sqlite:" + directory.resolve("profiles.db");
        try (Connection db = DriverManager.getConnection(url);
                Statement statement = db.createStatement()) {
            statement.executeUpdate(SqlFixture.CORRUPT_CLAIM_TIME);
            reject("claim", "accountId", id, "challengeId", challenge, "answers", answers);
            statement.executeUpdate(SqlFixture.RESTORE_CLAIM_TIME);
        }
        JsonObject retry = ok("claim", "accountId", id,
                "challengeId", challenge, "answers", answers);
        assertEquals("ALREADY_AWARDED", retry.get("outcome").getAsString());
        JsonObject account = retry.getAsJsonObject("account");
        assertEquals("400", account.get("balance").getAsString());
        assertEquals(2, account.getAsJsonArray("history").size());
    }

    @Test
    void chipStringsPreserveIntegersAboveJavascriptSafeRange() throws SQLException {
        String id = register("Deep Stack").get("accountId").getAsString();
        long chips = 9_007_199_254_740_993L;
        setBalance(id, chips);
        reject("start", "seats", List.of(Map.of("accountId", id, "buyIn", chips)));
        Map<String, String> seat = Map.of("accountId", id, "buyIn", "9007199254740993");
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
        connectWithProductionCredentials();
        String input = "{\n{\"op\":\"profiles\"}\n";
        StringWriter sink = new StringWriter();
        try (BufferedReader reader = new BufferedReader(new StringReader(input));
                BufferedWriter writer = new BufferedWriter(sink)) {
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

        executeFixture(SqlFixture.REJECT_HAND);
        payments.removeFirst().run();
        JsonObject failed = ok("state");
        assertEquals("SETTLEMENT_FAILED", failed.get("lifecycle").getAsString());
        assertFalse(failed.get("paid").getAsBoolean());
        assertTrue(turn(failed, "history").getAsJsonArray("hands").isEmpty());
        assertEquals(failed, ok("state"));
        assertTrue(payments.isEmpty());
        rejectTurn(failed, "next");

        executeFixture(SqlFixture.DROP_REJECT_HAND);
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
            JsonObject overview = ok("overview", "accountId", id);
            assertEquals(1, overview.getAsJsonArray("history").size());
            JsonObject receipt = overview.getAsJsonArray("history").get(0).getAsJsonObject();
            assertEquals(paid.get("handId"), receipt.get("handId"));
            assertFalse(receipt.get("sessionId").getAsString().isBlank());
            assertEquals(paid.getAsJsonObject("funds").getAsJsonObject(id).get("net"),
                    receipt.get("sessionNet"));
            JsonObject metrics = overview.getAsJsonObject("metrics");
            assertEquals(1, metrics.get("handsPlayed").getAsInt());
            JsonObject rates = metrics.getAsJsonObject("rates");
            assertEquals(0.0, rates.get("vpip").getAsDouble());
            assertEquals(0.0, rates.get("pfr").getAsDouble());
        }
    }

    private void executeFixture(String sql) throws SQLException {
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
        ProfileService profiles = controllerProfiles(database);
        DesktopAccounts accounts = new DesktopAccounts(profiles, Instant::now);
        AmbiguousSaveStore ambiguous = new AmbiguousSaveStore(database);
        ArrayDeque<Runnable> completions = new ArrayDeque<>();
        DesktopTable table = new DesktopTable(new SetupSession(), profiles, ambiguous, accounts,
                botJobs, payments::add, completions::add);
        DesktopRequest opening = sixHumanSeats(accounts);
        Map<String, Object> started = table.start(opening);
        JsonObject game = JSON.toJsonTree(started).getAsJsonObject();
        for (int fold = 0; fold < 5; fold++) {
            String id = actor(game).get("accountId").getAsString();
            DesktopRequest reveal = currentRequest(game, Map.of("accountId", id));
            table.handle("reveal", reveal);
            DesktopRequest action = currentRequest(game, Map.of("accountId", id, "action", "FOLD"));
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

    private static DesktopRequest sixHumanSeats(DesktopAccounts accounts)
            throws IOException, GeneralSecurityException {
        List<Map<String, String>> seats = new ArrayList<>();
        for (int seat = 0; seat < 6; seat++) {
            DesktopRequest signup = request(Map.of("name", "Seat " + seat, "password", "secret9"));
            String id = (String) accounts.register(signup).get("accountId");
            seats.add(Map.of("accountId", id, "buyIn", "400"));
        }
        return request(Map.of("seats", seats));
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
        DesktopBridge desktop = DesktopBridge.open(directory, () -> {
            commandThreads.add(Thread.currentThread());
            return Instant.EPOCH;
        }, botJobs, payments::add, Runnable::run);
        String register = "{\"op\":\"register\",\"name\":\"Owner\",\"password\":\"poker123\"}\n";
        StringWriter sink = new StringWriter();

        try (BufferedReader reader = new BufferedReader(new StringReader(register + register));
                BufferedWriter writer = new BufferedWriter(sink)) {
            serve(desktop, reader, writer);

            assertEquals(2L, sink.toString().lines().count(),
                    "Both replies must reach the caller while the output pipe is open.");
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
        String visitor = register("Visitor").get("accountId").getAsString();
        seats.add(Map.of("accountId", visitor, "seat", 5));
        for (int count = 0; count <= 6; count++) {
            JsonObject plan = ok("lobby", "seats", seats);
            assertEquals(count > 0, plan.get("canStart").getAsBoolean());
            assertEquals(6 - count, plan.get("bots").getAsInt());
            assertEquals(count, plan.getAsJsonArray("seats").size());
            if (count == 1) {
                JsonObject only = plan.getAsJsonArray("seats").get(0).getAsJsonObject();
                assertEquals(0, only.get("seat").getAsInt());
                assertNotEquals(visitor, only.get("accountId").getAsString());
                assertEquals("400", only.get("buyIn").getAsString());
            }
            if (count == 5) {
                seats.set(0, Map.of("accountId", visitor, "seat", 5, "buyIn", "400"));
            } else if (count < 5) {
                String id = register("Seat " + count).get("accountId").getAsString();
                seats.add(Map.of("accountId", id, "seat", count, "buyIn", "400"));
            }
        }
        assertEquals("2000", ok("overview", "accountId", visitor).get("balance").getAsString());
    }

    @Test
    void previewOmitsDraftsWhileStartValidatesEveryEntryInOrder() {
        String ready = register("Ready").get("accountId").getAsString();
        List<Map<String, Object>> seats = List.of(
                Map.of("seat", 6),
                Map.of("accountId", ready, "buyIn", "400"));

        JsonArray funded = ok("lobby", "seats", seats).getAsJsonArray("seats");
        assertEquals(1, funded.size());
        JsonObject confirmed = funded.get(0).getAsJsonObject();
        assertEquals(ready, confirmed.get("accountId").getAsString());
        assertEquals(0, confirmed.get("seat").getAsInt());
        assertError("Invalid or missing field: accountId.", call("start", "seats", seats));

        List<Object> malformedSeats = List.of(Map.of("accountId", "unknown", "buyIn", "400"), 7);
        assertError("Sign in to this account first.", call("lobby", "seats", malformedSeats));
        assertError("Sign in to this account first.", call("start", "seats", malformedSeats));
    }

    @Test
    void lobbyQuotesWholeChipsAgainstTheSignedInAccountsCurrentBalance() throws SQLException {
        String id = register("Buyer").get("accountId").getAsString();
        setBalance(id, 500);
        for (String amount : List.of("399", "501", "-400", "400.1", "1e3", "+401")) {
            reject("buyInQuote", "accountId", id, "buyIn", amount);
            reject("lobby", "seats", List.of(Map.of("accountId", id, "buyIn", amount)));
        }
        for (String amount : List.of("400", "500")) {
            JsonObject quote = ok("buyInQuote", "accountId", id, "buyIn", amount);
            assertEquals(amount, quote.get("buyIn").getAsString());
        }
        JsonObject defaultQuote = ok("buyInQuote", "accountId", id, "buyIn", "");
        assertEquals("500", defaultQuote.get("buyIn").getAsString());
        setBalance(id, 399);
        reject("buyInQuote", "accountId", id, "buyIn", "");
        setBalance(id, 9007199254740993L);
        JsonObject large = ok("buyInQuote", "accountId", id, "buyIn", "9007199254740993");
        assertEquals("9007199254740993", large.get("buyIn").getAsString());
        ok("logout", "accountId", id);
        reject("buyInQuote", "accountId", id, "buyIn", "400");
    }

    private void setBalance(String id, long chips) throws SQLException {
        String url = "jdbc:sqlite:" + directory.resolve("profiles.db");
        try (Connection connection = DriverManager.getConnection(url);
                PreparedStatement update = connection.prepareStatement(SqlFixture.SET_BALANCE)) {
            update.setLong(1, chips);
            update.setString(2, id);
            assertEquals(1, update.executeUpdate());
        }
    }

    @Test
    void immediateShowingNeverRestoresAFoldedClaimAndAllInsExposeBeforeTheFlop() {
        JsonObject game = fullTable(true);
        String folded = actor(game).get("playerId").getAsString();
        String account = actor(game).get("accountId").getAsString();
        game = humanAction(game, "FOLD");
        turn(game, "switchOwner", "accountId", account, "password", "poker123");
        game = turn(game, "disclose", "accountId", account, "choice", "SHOW");
        assertEquals(2, game.getAsJsonObject("shown").getAsJsonArray(folded).size());
        game = humanAction(game, "RAISE", "target", "400");
        assertEquals(1, game.getAsJsonObject("shown").size());
        game = humanAction(game, "CALL");
        assertEquals(1, game.getAsJsonObject("shown").size());
        game = humanAction(game, "FOLD");
        game = humanAction(game, "FOLD");
        String closingSeat = actor(game).get("playerId").getAsString();
        game = turn(game, "foldAndShow", "accountId", actor(game).get("accountId"));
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
        for (JsonElement item : events) {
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
        String first = actor(game).get("playerId").getAsString();
        game = humanAction(game, "CHECK");
        if (aggressive) {
            game = humanAction(game, "BET", "target", "20");
            first = actor(game).get("playerId").getAsString();
            game = humanAction(game, "RAISE", "target", "40");
        }
        while (!game.has("showActor")) {
            game = passive(game);
        }
        assertEquals(first, game.get("showActor").getAsString());
        assertFalse(game.get("result").isJsonObject());
        rejectTurn(game, "retrySettlement");
        JsonObject firstSeat = game.getAsJsonArray("players").get(0).getAsJsonObject();
        assertTurnError(game, "Only the current human may take this turn.", "reveal",
                "accountId", firstSeat.get("accountId"));
        int mucked = 0;
        int seatsAtShowdown = game.getAsJsonArray("players").size();
        while (game.has("showActor") && mucked < seatsAtShowdown) {
            String player = game.get("showActor").getAsString();
            JsonArray seats = game.getAsJsonArray("players");
            String account = seats.asList().stream().map(value -> value.getAsJsonObject())
                    .filter(seat -> seat.get("playerId").getAsString().equals(player)).findFirst()
                    .orElseThrow().get("accountId").getAsString();
            turn(game, "handoff", "accountId", account);
            game = turn(game, "disclose", "accountId", account, "choice", "MUCK");
            mucked++;
        }
        assertFalse(game.has("showActor"), "A full round must resolve every claim");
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
            String id = register("Seat " + seat).get("accountId").getAsString();
            seats.add(Map.of("accountId", id, "buyIn", "400"));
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
        if (op.equals("act") || op.equals("foldAndShow")) {
            ok("reveal", turnArgs(game, new Object[]{"accountId", actor(game).get("accountId")}));
        }
        return ok(op, turnArgs(game, args));
    }

    private void assertTurnError(JsonObject game, String message, String op, Object... args) {
        assertError(message, call(op, turnArgs(game, args)));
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
            new DesktopMain(desktop, owner).serve(reader, writer);
        } finally {
            owner.shutdownNow();
        }
    }

    private static final class ObservedPasswordHasher implements PasswordHasher {
        private final Pbkdf2PasswordHasher delegate = new Pbkdf2PasswordHasher(
                new SecureRandom()::nextBytes, DesktopBridgeIntegrationTest::deriveWithOneIteration);
        private final Consumer<char[]> onVerification;

        ObservedPasswordHasher(Consumer<char[]> onVerification) {
            this.onVerification = onVerification;
        }

        @Override
        public PasswordHash hash(char[] password) throws GeneralSecurityException {
            return delegate.hash(password);
        }

        @Override
        public boolean matches(char[] password, PasswordHash stored)
                throws GeneralSecurityException {
            onVerification.accept(password);
            return delegate.matches(password, stored);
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
