package application;

import domain.model.*;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import persistence.SqliteProfileRepository;
import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
class FundedLifecycleIntegrationTest {
    private static final char[] PASSWORD = "PokerPlayer123".toCharArray();
    @TempDir Path directory;

    @Test
    void openingAndContinuingAFundedTableEachDealExactlyThePublishedHand() {
        List<String> dealtHands = new ArrayList<>();
        InitialDeal realDealer = new InitialDeal(new Random(380));
        UnaryOperator<GameState> recordDeal = table -> {
            dealtHands.add(table.getHandId());
            return realDealer.deal(table);
        };
        GameInitializer initializer = new GameInitializer(new GameSetup()::create, recordDeal);
        SetupSession session = new SetupSession(initializer);

        FundedTableFixture.open(session, GameConfig.SEAT_COUNT);
        String opening = session.getView().orElseThrow().getHandId();
        List<String> openingDeals = List.copyOf(dealtHands);
        for (int folder = 1; folder < GameConfig.SEAT_COUNT; folder++) {
            act(session, ActionType.FOLD);
        }
        session.settleHand();
        session.nextHand();
        String continuation = session.getView().orElseThrow().getHandId();
        assertNotEquals(opening, continuation);
        assertAll(
                () -> assertEquals(List.of(opening), openingDeals),
                () -> assertEquals(List.of(opening, continuation), dealtHands));
    }

    @Test
    void pmC01CompletedShowdownSurvivesRestartWhileNewMatchesResetStacks()
            throws IOException, GeneralSecurityException {
        SqliteProfileRepository repository = new SqliteProfileRepository(directory);
        ProfileService profiles = new ProfileService(repository);
        PlayerProfile profile = profiles.create("玩家", PASSWORD);
        AuthenticatedProfile account = profiles.login(profile.getProfileId(),
                PASSWORD).orElseThrow();
        SetupSession session = session();
        open(session, profiles, account, repository);
        String playerId = session.getView().orElseThrow().getPlayers().get(0).getId();
        assertNotEquals(profile.getProfileId(), playerId);
        assertEquals(Map.of(playerId, profile.getProfileId()), session.getProfileIds());
        assertThrows(UnsupportedOperationException.class, () -> session.getProfileIds().clear());
        for (int i = 0; i < 5; i++) act(session, ActionType.CALL);
        act(session, ActionType.CHECK);
        for (int i = 0; i < 18; i++) act(session, ActionType.CHECK);
        assertEquals(0, profiles.getLifetimeStatistics(account).getHandsPlayed());
        Settlement paid = session.settleHand();
        assertEquals(20L, paid.getPayouts().get(playerId));
        assertEquals(1, session.getStatistics().get(playerId).getHandsPlayed());
        assertEquals(1, profiles.getLifetimeStatistics(account).getHandsPlayed());
        assertEquals(100, profiles.getLifetimeStatistics(account).getRates().get(0)
                .orElseThrow());
        String completed = session.getView().orElseThrow().getHandId();
        session.nextHand();
        assertEquals(Map.of(playerId, profile.getProfileId()), session.getProfileIds());
        assertEquals(1, profiles.getLifetimeStatistics(account).getHandsPlayed());
        ProfileService reopened = new ProfileService(new SqliteProfileRepository(directory));
        AuthenticatedProfile login = reopened.login(profile.getProfileId(), PASSWORD).orElseThrow();
        assertEquals(1, reopened.getLifetimeStatistics(login).getHandsPlayed());
        assertEquals(2_000, reopened.getChipBalance(login));
        assertEquals(100, reopened.getLifetimeStatistics(login).getRates().get(9).orElseThrow());
        assertTrue(repository.load().get(0).getStatistics()
                .getCompletedHandIds().contains(completed));
        SetupSession nextMatch = session();
        open(nextMatch, reopened, login, repository);
        String nextId = nextMatch.getView().orElseThrow().getPlayers().get(0).getId();
        assertNotEquals(playerId, nextId);
        assertEquals(1000, nextMatch.getView().orElseThrow().getPlayers().get(0).getChipStack());
        assertEquals(0, nextMatch.getStatistics().get(nextId).getHandsPlayed());
        assertEquals(1, reopened.getLifetimeStatistics(login).getHandsPlayed());
        for (int i = 0; i < 5; i++) act(nextMatch, ActionType.FOLD);
        nextMatch.settleHand();
        assertEquals(2, reopened.getLifetimeStatistics(login).getHandsPlayed());
    }

    @Test
    void pmC02FailedSaveDoesNotPayChipsOrPublishStatsAndRetryCountsOnce()
            throws IOException, GeneralSecurityException {
        SqliteProfileRepository disk = new SqliteProfileRepository(directory);
        FailingRepository repo = new FailingRepository(disk);
        ProfileService profiles = new ProfileService(repo.delegate);
        PlayerProfile profile = profiles.create("Player", PASSWORD);
        AuthenticatedProfile account = profiles.login(profile.getProfileId(),
                PASSWORD).orElseThrow();
        SetupSession session = session();
        open(session, profiles, account, repo);
        for (int i = 0; i < 5; i++) act(session, ActionType.FOLD);
        SetupView before = session.getView().orElseThrow();
        long savedBalance = profiles.getChipBalance(account);
        repo.fail = true;
        assertSame(repo.failure,
                assertThrows(UncheckedIOException.class, session::settleHand).getCause());
        assertEquals(before.getPhase(), session.getView().orElseThrow().getPhase());
        assertEquals(before.getPot(), session.getView().orElseThrow().getPot());
        assertTrue(session.getSettlement().isEmpty());
        assertTrue(session.getStatistics().values().stream()
                .allMatch(s -> s.getHandsPlayed() == 0));
        assertEquals(0, profiles.getLifetimeStatistics(account).getHandsPlayed());
        assertEquals(savedBalance, profiles.getChipBalance(account));
        assertThrows(IllegalStateException.class, session::nextHand);
        repo.fail = false;
        session.settleHand();
        assertEquals(1, profiles.getLifetimeStatistics(account).getHandsPlayed());
        assertThrows(IllegalStateException.class, session::settleHand);
        assertEquals(6000, session.getView().orElseThrow().getPlayers().stream()
                .mapToLong(Player::getChipStack).sum());
    }

    @Test
    void pmC03RejectedRestartPreservesBindingAndAValidRestartBindsTheAccount()
            throws IOException, GeneralSecurityException {
        SqliteProfileRepository repository = new SqliteProfileRepository(directory);
        ProfileService profiles = new ProfileService(repository);
        PlayerProfile profile = profiles.create("Player", PASSWORD);
        AuthenticatedProfile account = profiles.login(profile.getProfileId(),
                PASSWORD).orElseThrow();
        SetupSession session = session();
        assertTrue(session.getProfileIds().isEmpty());
        open(session, profiles, account, repository);
        Map<String, String> before = session.getProfileIds();
        session.revealCards();
        assertEquals(2, session.getView().orElseThrow().getHoleCards().size());
        assertThrows(IllegalArgumentException.class,
                () -> session.startSeatedTable(profiles, Map.of(), repository, Map.of()));
        assertTrue(session.getView().orElseThrow().getHoleCards().isEmpty());
        assertThrows(IllegalArgumentException.class,
                () -> session.startSeatedTable(profiles, Map.of(0, account, 1, account),
                        repository, Map.of(profile.getProfileId(), 1000L)));
        assertThrows(IllegalArgumentException.class,
                () -> {
                    SqliteProfileRepository otherRepository = new SqliteProfileRepository(directory);
                    ProfileService otherService = new ProfileService(otherRepository);
                    open(session, otherService, account, repository);
                });
        assertEquals(before, session.getProfileIds());
        open(session, profiles, account, repository);
        assertNotEquals(before.keySet(), session.getProfileIds().keySet());
        assertEquals(List.of(profile.getProfileId()),
                List.copyOf(session.getProfileIds().values()));
        assertEquals(0, profiles.getLifetimeStatistics(account).getHandsPlayed());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void pmC04RejectsInitializerSeatMismatchWithoutPublishingATable(boolean extraHuman)
            throws IOException, GeneralSecurityException {
        SqliteProfileRepository repository = new SqliteProfileRepository(directory);
        ProfileService profiles = new ProfileService(repository);
        PlayerProfile profile = profiles.create("Player", PASSWORD);
        AuthenticatedProfile account = profiles.login(profile.getProfileId(),
                PASSWORD).orElseThrow();
        Set<Integer> wrongSeats = extraHuman ? Set.of(0, 1) : Set.of(1);
        GameState wrongRoster = new GameSetup().create(wrongSeats);
        GameInitializer initializer = new GameInitializer(seats -> wrongRoster,
                java.util.function.UnaryOperator.identity());
        SetupSession session = new SetupSession(initializer);
        assertThrows(IllegalArgumentException.class,
                () -> open(session, profiles, account, repository));
        assertTrue(session.getView().isEmpty());
        assertTrue(session.getProfileIds().isEmpty());
    }

    @Test
    void pmC05DurableSaveFollowedByReportedFailureRetriesWithoutDoubleCounting()
            throws IOException, GeneralSecurityException {
        FailingRepository repo = new FailingRepository(new SqliteProfileRepository(directory));
        ProfileService profiles = new ProfileService(repo.delegate);
        PlayerProfile profile = profiles.create("Player", PASSWORD);
        AuthenticatedProfile account = profiles.login(profile.getProfileId(),
                PASSWORD).orElseThrow();
        SetupSession session = session();
        open(session, profiles, account, repo);
        for (int i = 0; i < 5; i++) act(session, ActionType.FOLD);
        repo.failAfterSave = true;
        assertThrows(UncheckedIOException.class, session::settleHand);
        assertTrue(session.getSettlement().isEmpty());
        assertTrue(session.getStatistics().values().stream()
                .allMatch(s -> s.getHandsPlayed() == 0));
        ProfileService reopened = new ProfileService(new SqliteProfileRepository(directory));
        AuthenticatedProfile login = reopened.login(profile.getProfileId(), PASSWORD).orElseThrow();
        assertEquals(1, reopened.getLifetimeStatistics(login).getHandsPlayed());
        // The first save committed and then failed. Retry must reuse the original receipt.
        session.settleHand();
        assertEquals(1, profiles.getLifetimeStatistics(account).getHandsPlayed());
        Map<String, StatisticsView> statistics = session.getStatistics();
        String seatedPlayerId = session.getProfileIds().keySet().iterator().next();
        assertEquals(1, statistics.get(seatedPlayerId).getHandsPlayed());
        assertEquals(6000, session.getView().orElseThrow().getPlayers().stream()
                .mapToLong(Player::getChipStack).sum());
    }

    @Test
    void pmC06RaisedProfileHandPersistsExactStatisticsAfterRestart()
            throws IOException, GeneralSecurityException {
        SqliteProfileRepository repository = new SqliteProfileRepository(directory);
        ProfileService profiles = new ProfileService(repository);
        PlayerProfile profile = profiles.create("Player", PASSWORD);
        AuthenticatedProfile account =
                profiles.login(profile.getProfileId(), PASSWORD).orElseThrow();
        SetupSession session = session();
        open(session, profiles, account, repository);
        String playerId = session.getView().orElseThrow().getPlayers().get(0).getId();
        wager(session, ActionType.RAISE, 40); // Seat 3 opens.
        act(session, ActionType.CALL); // Seat 4.
        act(session, ActionType.CALL); // Seat 5.
        wager(session, ActionType.RAISE, 80); // Profile at seat 0 three-bets.
        while (session.getView().orElseThrow().getPhase() == GamePhase.PREFLOP) {
            act(session, session.getAvailableActions().contains(ActionType.CALL)
                    ? ActionType.CALL : ActionType.CHECK);
        }
        for (int index = 0; index < 5; index++) {
            act(session, ActionType.CHECK);
        }
        wager(session, ActionType.BET, 40); // Final preflop aggressor makes a flop c-bet.
        for (int index = 0; index < 5; index++) {
            act(session, ActionType.CALL);
        }
        while (session.getResult().isEmpty()) {
            act(session, ActionType.CHECK);
        }
        assertEquals(720, session.getView().orElseThrow().getPot());
        assertEquals(0, profiles.getLifetimeStatistics(account).getHandsPlayed());
        session.settleHand();
        StatisticsView current = session.getStatistics().get(playerId);
        assertEquals(1, current.getHandsPlayed());
        for (int metric : new int[]{0, 1, 3, 6}) {
            assertEquals(100, current.getRates().get(metric).orElseThrow());
        }
        ProfileService reopened = new ProfileService(new SqliteProfileRepository(directory));
        AuthenticatedProfile login = reopened.login(profile.getProfileId(), PASSWORD).orElseThrow();
        StatisticsView persisted = reopened.getLifetimeStatistics(login);
        assertEquals(current.getHandsPlayed(), persisted.getHandsPlayed());
        assertEquals(current.getRates(), persisted.getRates());
        assertEquals(6000, session.getView().orElseThrow().getPlayers().stream()
                .mapToLong(Player::getChipStack).sum());
        session.nextHand();
        assertEquals(Map.of(playerId, profile.getProfileId()), session.getProfileIds());
        assertEquals(1, profiles.getLifetimeStatistics(account).getHandsPlayed());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void pmC07AdaptiveProfileHandPreservesLearningAndRetriesSettlement(boolean afterSave)
            throws IOException, GeneralSecurityException {
        FailingRepository repository = new FailingRepository(new SqliteProfileRepository(directory));
        ProfileService profiles = new ProfileService(repository.delegate);
        PlayerProfile profile = profiles.create("Player", PASSWORD);
        AuthenticatedProfile account =
                profiles.login(profile.getProfileId(), PASSWORD).orElseThrow();
        SetupSession session = BotFixtures.seededTableSession();
        open(session, profiles, account, repository);
        Map<String, String> bindings = session.getProfileIds();
        String player = bindings.keySet().iterator().next();
        String observer = session.getView().orElseThrow().getPlayers().get(5).getId();
        BotFixtures.playAdaptiveHandToResult(session);
        Map<String, bot.learning.OpponentBeliefs> beliefs = session.getBotBeliefs(observer);
        assertTrue(beliefs.values().stream().anyMatch(b -> b.getObservedDecisions() > 0));
        SetupView before = session.getView().orElseThrow();
        repository.fail = !afterSave;
        repository.failAfterSave = afterSave;
        assertThrows(UncheckedIOException.class, session::settleHand);
        assertTrue(session.getSettlement().isEmpty());
        assertEquals(before.getPlayers(), session.getView().orElseThrow().getPlayers());
        assertEquals(before.getPot(), session.getView().orElseThrow().getPot());
        assertEquals(0, session.getStatistics().get(player).getHandsPlayed());
        assertEquals(afterSave ? 1 : 0, profiles.getLifetimeStatistics(account).getHandsPlayed());
        assertEquals(beliefs, session.getBotBeliefs(observer));
        repository.fail = false;
        session.settleHand();
        assertEquals(1, session.getStatistics().get(player).getHandsPlayed());
        assertEquals(1, profiles.getLifetimeStatistics(account).getHandsPlayed());
        assertThrows(IllegalStateException.class, session::settleHand);
        assertEquals(6000, session.getView().orElseThrow().getPlayers().stream()
                .mapToLong(Player::getChipStack).sum());
        ProfileService reopened = new ProfileService(new SqliteProfileRepository(directory));
        AuthenticatedProfile login = reopened.login(profile.getProfileId(), PASSWORD).orElseThrow();
        assertEquals(session.getStatistics().get(player).getRates(),
                reopened.getLifetimeStatistics(login).getRates());
        session.nextHand();
        assertEquals(bindings, session.getProfileIds());
        assertEquals(beliefs, session.getBotBeliefs(observer));
        assertEquals(1, profiles.getLifetimeStatistics(account).getHandsPlayed());
    }

    @Test
    void pmC08ProfileRestartRejectsOldBotTurnsAndResetsLearning()
            throws IOException, GeneralSecurityException {
        SqliteProfileRepository repository = new SqliteProfileRepository(directory);
        ProfileService profiles = new ProfileService(repository);
        PlayerProfile profile = profiles.create("Player", PASSWORD);
        AuthenticatedProfile account =
                profiles.login(profile.getProfileId(), PASSWORD).orElseThrow();
        SetupSession session = BotFixtures.seededTableSession();
        open(session, profiles, account, repository);
        BotTurn old = session.getBotTurn(32).orElseThrow();
        session.submitAction(BotFixtures.passive(session));
        open(session, profiles, account, repository);
        Map<String, String> bindings = session.getProfileIds();
        session.revealCards();
        assertFalse(session.applyBotDecision(old, new ActionRequest(
                old.getView().getViewerId(), ActionType.CALL)));
        assertTrue(session.getAcceptedActions().isEmpty());
        assertEquals(2, session.getView().orElseThrow().getHoleCards().size());
        BotTurn current = session.getBotTurn(32).orElseThrow();
        assertTrue(session.isCurrentBotTurn(current));
        assertTrue(session.getBotBeliefs(current.getView().getViewerId()).values().stream()
                .allMatch(b -> b.getObservedDecisions() == 0));
        assertEquals(profile.getProfileId(), bindings.values().iterator().next());
        assertEquals(0, profiles.getLifetimeStatistics(account).getHandsPlayed());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void w8E01AsyncFailureAndRetryPublishOnlyFromTheOwner(boolean afterSave)
            throws IOException, GeneralSecurityException {
        FailingRepository repo = new FailingRepository(new SqliteProfileRepository(directory));
        ProfileService profiles = new ProfileService(repo.delegate);
        PlayerProfile profile = profiles.create("Player", PASSWORD);
        AuthenticatedProfile account =
                profiles.login(profile.getProfileId(), PASSWORD).orElseThrow();
        SetupSession session = session();
        open(session, profiles, account, repo);
        for (int index = 0; index < 5; index++) {
            act(session, ActionType.FOLD);
        }
        verifyAsyncRetry(session, profiles, account, repo, afterSave);
    }

    @Test
    void savedAsyncHandWaitsForOwnerBeforePublishing()
            throws IOException, GeneralSecurityException {
        SqliteProfileRepository repository = new SqliteProfileRepository(directory);
        ProfileService profiles = new ProfileService(repository);
        PlayerProfile profile = profiles.create("Player", PASSWORD);
        AuthenticatedProfile account =
                profiles.login(profile.getProfileId(), PASSWORD).orElseThrow();
        SetupSession session = session();
        open(session, profiles, account, repository);
        for (int index = 0; index < 5; index++) {
            act(session, ActionType.FOLD);
        }
        PreparedSettlement prepared = session.prepareSettlement();
        Queue<Runnable> worker = new ArrayDeque<>();
        Queue<Runnable> owner = new ArrayDeque<>();
        List<Boolean> outcomes = new ArrayList<>();
        long pot = session.getView().orElseThrow().getPot();
        session.settleHand(worker::add, owner::add, outcomes::add);
        worker.remove().run();
        assertTrue(prepared.isSaved());
        session.revealCards();
        assertEquals(2, session.getView().orElseThrow().getHoleCards().size());
        assertThrows(IllegalStateException.class, () -> session.publishSettlement(prepared));
        assertTrue(session.getView().orElseThrow().getHoleCards().isEmpty());
        assertTrue(session.getSettlement().isEmpty());
        assertEquals(pot, session.getView().orElseThrow().getPot());
        assertTrue(outcomes.isEmpty());
        owner.remove().run();
        assertEquals(List.of(true), outcomes);
        assertTrue(session.getSettlement().isPresent());
        assertEquals(1, profiles.getLifetimeStatistics(account).getHandsPlayed());
    }

    private static void verifyAsyncRetry(SetupSession session, ProfileService profiles,
            AuthenticatedProfile account, FailingRepository repo, boolean afterSave)
            throws IOException {
        Queue<Runnable> worker = new ArrayDeque<>();
        Queue<Runnable> owner = new ArrayDeque<>();
        List<Boolean> outcomes = new ArrayList<>();
        SetupView original = session.getView().orElseThrow();
        String player = original.getPlayers().get(0).getId();
        repo.fail = !afterSave;
        repo.failAfterSave = afterSave;
        assertThrows(RejectedExecutionException.class, () -> session.settleHand(task -> {
            throw new RejectedExecutionException("Worker unavailable");
        }, owner::add, outcomes::add));
        assertTrue(outcomes.isEmpty());

        session.settleHand(worker::add, owner::add, outcomes::add);
        assertThrows(IllegalStateException.class,
                () -> session.settleHand(worker::add, owner::add, outcomes::add));
        assertThrows(IllegalStateException.class, session::settleHand);
        assertThrows(IllegalStateException.class, () -> open(session, profiles, account, repo));
        assertThrows(IllegalStateException.class, () -> session.quit(player));
        assertThrows(IllegalStateException.class, session::nextHand);
        assertEquals(1, worker.size());

        worker.remove().run();
        assertTrue(outcomes.isEmpty());
        owner.remove().run();
        assertEquals(List.of(false), outcomes);
        assertTrue(session.getSettlement().isEmpty());
        assertEquals(original.getPot(), session.getView().orElseThrow().getPot());
        assertEquals(0, session.getStatistics().get(player).getHandsPlayed());
        assertEquals(afterSave ? 1 : 0, profiles.getLifetimeStatistics(account).getHandsPlayed());

        repo.fail = false;
        session.settleHand(worker::add, owner::add, outcomes::add);
        worker.remove().run();
        assertTrue(session.getSettlement().isEmpty());
        assertEquals(1, profiles.getLifetimeStatistics(account).getHandsPlayed());
        owner.remove().run();
        assertEquals(List.of(false, true), outcomes);
        assertTrue(session.getSettlement().isPresent());
        assertEquals(1, session.getStatistics().get(player).getHandsPlayed());
        assertEquals(6000, session.getView().orElseThrow().getPlayers().stream()
                .mapToLong(Player::getChipStack).sum());
    }

    private static void wager(SetupSession session, ActionType type, long target) {
        SetupView view = session.getView().orElseThrow();
        String actor = view.getPlayers().get(view.getCurrentActorSeat()).getId();
        session.submitAction(new ActionRequest(actor, type, target));
    }

    private static SetupSession session() {
        Random dealer = new Random() {
            private static final long serialVersionUID = 1L;
            @Override public int nextInt(int bound) {
                return 0;
            }
        };
        Random deck = new Random() {
            private static final long serialVersionUID = 1L;
            @Override public int nextInt(int bound) {
                return bound - 1;
            }
        };
        return FundedTableFixture.session(new GameConfig(), dealer, deck);
    }

    private static void act(SetupSession session, ActionType type) {
        SetupView view = session.getView().orElseThrow();
        session.submitAction(new ActionRequest(view.getPlayers()
                .get(view.getCurrentActorSeat()).getId(), type));
    }

    private static void open(SetupSession session, ProfileService profiles,
            AuthenticatedProfile account, TableAccountStore store) {
        Map<Integer, AuthenticatedProfile> seats = Map.of(0, account);
        Map<String, Long> buyIns = Map.of(account.getProfile().getProfileId(), 1000L);
        session.startSeatedTable(profiles, seats, store, buyIns);
    }

    private static final class FailingRepository implements TableAccountStore {
        private final SqliteProfileRepository delegate;
        private final IOException failure = new IOException("Disk full");
        private boolean fail;
        private boolean failAfterSave;

        private FailingRepository(SqliteProfileRepository delegate) {
            this.delegate = delegate;
        }

        @Override
        public Map<String, Long> getBalances(java.util.Set<String> accountIds)
                throws IOException {
            return delegate.getBalances(accountIds);
        }

        @Override
        public void save(HandCompletion hand) throws IOException {
            if (fail) {
                throw failure;
            }
            delegate.save(hand);
            if (failAfterSave) {
                failAfterSave = false;
                throw failure;
            }
        }
    }
}
