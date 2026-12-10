package application;

import domain.model.BettingHistory;
import domain.model.BettingProgress;
import domain.model.BoardState;
import domain.model.Card;
import domain.model.GameConfig;
import domain.model.GamePhase;
import domain.model.GameState;
import domain.model.HandContext;
import domain.model.HandPositions;
import domain.model.Player;
import domain.model.PlayerProfile;
import domain.model.PlayerState;
import domain.model.PlayerStatus;
import domain.model.PlayerType;
import domain.model.Rank;
import domain.model.RoundState;
import domain.model.StoredProfile;
import domain.model.Suit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Opens funded sessions without filesystem access. Database tests use the real SQLite store. */
public final class FundedTableFixture {
    private static final long FUNDS = 100_000;

    private FundedTableFixture() { }

    public static SetupSession session(GameConfig config, Random button, Random deck) {
        return new SetupSession(new GameInitializer(config, button, deck));
    }

    /** Arranges a dealt snapshot for isolated engine tests with artificial chip stacks. */
    public static GameState dealtHand(GameInitializer initializer, Set<Integer> humanSeats) {
        return initializer.deal(initializer.prepareTable(humanSeats));
    }

    /** Fixed funded seats, with no cards at setup and one distinct pair per seat at preflop. */
    static GameState sixSeatOpening(GamePhase phase) {
        List<PlayerState> seats = new ArrayList<>();
        for (int seat = 0; seat < GameConfig.SEAT_COUNT; seat++) {
            int posted = seat == 1 ? 10 : seat == 2 ? 20 : 0;
            PlayerType type = seat == 0 ? PlayerType.HUMAN : PlayerType.BOT;
            Player player = new Player("p" + seat, seat, type, 1000 - posted);
            Rank rank = Rank.values()[seat];
            List<Card> holes = phase == GamePhase.SETUP ? List.of()
                    : List.of(new Card(rank, Suit.CLUBS), new Card(rank, Suit.DIAMONDS));
            seats.add(new PlayerState(player, PlayerStatus.ACTIVE, holes, posted, posted));
        }
        Set<String> live = Set.of("p0", "p1", "p2", "p3", "p4", "p5");
        HandContext hand = new HandContext(new GameConfig(), "fixed-opening",
                new HandPositions(0, 1, 2));
        RoundState round = new RoundState(phase, Optional.of("p3"),
                new BettingProgress(20, 20, live, live));
        return new GameState(hand, seats, new BoardState(List.of(), List.of()), round,
                new BettingHistory());
    }

    /** Runs the production dealer on the exact snapshot supplied by an integration test. */
    public static GameState dealPreparedTable(GameState table, Random deck) {
        return new InitialDeal(deck).deal(table);
    }

    public static void open(SetupSession session, int humanCount) {
        open(session, firstSeats(humanCount));
    }

    public static Set<Integer> firstSeats(int humanCount) {
        int firstUnavailableSeat = Math.min(humanCount, GameConfig.SEAT_COUNT + 1);
        return IntStream.range(0, firstUnavailableSeat).boxed().collect(Collectors.toSet());
    }

    public static void open(SetupSession session, Set<Integer> humanSeats) {
        ProfileService profiles = preauthenticatedProfiles();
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
        InitialDeal laterDeal = new InitialDeal(new Random(380));
        GameInitializer table = new GameInitializer(seats -> {
            openingRequested.set(true);
            return hand;
        }, readyToDeal -> openingRequested.getAndSet(false) ? hand : laterDeal.deal(readyToDeal));
        return new SetupSession(table);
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

    static ProfileService preauthenticatedProfiles() {
        return new ProfileService(new UnusedProfiles());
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
    }
}
