package application;

import domain.model.BettingEngine;
import domain.model.GameConfig;
import domain.model.GameState;
import domain.model.Player;
import domain.model.PlayerProfile;
import domain.model.PlayerType;
import domain.model.ShowdownResolver;
import domain.model.StoredProfile;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Opens funded sessions without filesystem access. Database tests use the real SQLite store. */
public final class FundedTableFixture {
    private static final long FUNDS = 100_000;

    private FundedTableFixture() { }

    public static SetupSession session(GameConfig config, Random button, Random deck) {
        GameInitializer initializer = new GameInitializer(config, button, new Random(380));
        return new SetupSession(initializer, new BettingEngine(), new ShowdownResolver(),
                HandStatistics::start, new NextHand(deck));
    }

    public static void open(SetupSession session, int humanCount) {
        open(session, firstSeats(humanCount));
    }

    public static Set<Integer> firstSeats(int humanCount) {
        int firstUnavailableSeat = Math.min(humanCount, GameConfig.SEAT_COUNT + 1);
        return IntStream.range(0, firstUnavailableSeat).boxed().collect(Collectors.toSet());
    }

    public static void open(SetupSession session, Set<Integer> humanSeats) {
        ProfileService profiles = new ProfileService(new UnusedProfiles());
        Map<Integer, AuthenticatedProfile> seats = new LinkedHashMap<>();
        Map<String, Long> buyIns = new LinkedHashMap<>();
        for (int seat : humanSeats) {
            String accountId = "fixture-account-" + seat;
            PlayerProfile identity = new PlayerProfile(accountId, "Player " + seat);
            seats.put(seat, new AuthenticatedProfile(profiles, identity));
            buyIns.put(accountId, BuyInLimits.DEFAULT);
        }
        session.startSeatedTable(profiles, seats, new TestFunds(), buyIns);
    }

    /** Starts from an independently arranged deal, including mid-hand and short-stack cases. */
    static SetupSession at(GameState hand) {
        SetupSession session = withOpening(hand);
        openFixedHand(session, hand);
        return session;
    }

    static SetupSession withOpening(GameState hand) {
        AtomicBoolean openingRequested = new AtomicBoolean();
        GameInitializer table = new GameInitializer(seats -> {
            openingRequested.set(true);
            return hand;
        }, UnaryOperator.identity());
        InitialDeal laterDeal = new InitialDeal(new Random(380));
        NextHand dealing = new NextHand(readyToDeal -> openingRequested.getAndSet(false)
                ? hand : laterDeal.deal(readyToDeal));
        return new SetupSession(table, new BettingEngine(), new ShowdownResolver(),
                HandStatistics::start, dealing);
    }

    static void openFixedHand(SetupSession session, GameState hand) {
        Set<Integer> humanSeats = hand.getPlayers().stream()
                .filter(player -> player.getType() == PlayerType.HUMAN)
                .map(Player::getSeat)
                .collect(Collectors.toSet());
        open(session, humanSeats);
    }

    private static final class TestFunds implements TableAccountStore {
        @Override
        public Map<String, Long> getBalances(Set<String> accountIds) {
            Map<String, Long> balances = new LinkedHashMap<>();
            accountIds.forEach(accountId -> balances.put(accountId, FUNDS));
            return Map.copyOf(balances);
        }

        @Override
        public void save(HandCompletion hand) {
            // Poker-rule tests exercise the session with a successful storage boundary.
        }
    }

    private static final class UnusedProfiles implements ProfileRepository {
        @Override
        public List<StoredProfile> load() {
            throw new AssertionError("These tests use preauthenticated handles.");
        }

        @Override
        public void insert(StoredProfile profile) {
            throw new AssertionError("These tests do not register profiles.");
        }

        @Override
        public void save(List<StoredProfile> profiles) {
            throw new AssertionError("These tests do not edit profiles.");
        }
    }
}
