package domain.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Creates a new six-seat match. Deal cards before accepting actions in its first hand. */
public final class GameSetup {
    private final GameConfig config;
    private final Random dealerRandom;

    public GameSetup() {
        this(new GameConfig(), new Random());
    }

    /** Inject a seeded/random test source to control the uniform occupied-seat selection. */
    public GameSetup(GameConfig config, Random random) {
        this.config = config;
        this.dealerRandom = random;
    }

    /**
     * Humans take seats 0..humanCount-1; bots fill the rest. Every call starts a new match,
     * with new participant IDs and a new first-hand ID. This method does not resume a match.
     * @throws IllegalArgumentException unless humanCount is between one and six
     */
    public GameState create(int humanCount) {
        return create(firstSeats(humanCount));
    }

    public static Set<Integer> firstSeats(int humanCount) {
        requireHumanCount(humanCount);
        return IntStream.range(0, humanCount)
                .boxed().collect(Collectors.toSet());
    }

    /** Starts with a random button and one bot in each unselected physical seat. */
    public GameState create(Set<Integer> humanSeats) {
        requireHumanCount(humanSeats.size());
        if (humanSeats.stream().anyMatch(seat -> !SeatOrder.isValidSeat(seat))) {
            throw new IllegalArgumentException("Choose a seat on this table.");
        }
        String matchId = UUID.randomUUID().toString();
        SeatOrder seats = new SeatOrder(createPlayers(matchId, humanSeats));
        int dealer = dealerRandom.nextInt(config.getSeatCount());
        HandPositions positions = seats.positionsFor(dealer);
        List<PlayerState> players = postBlinds(seats, positions, config);
        int actorSeat = seats.firstPreflopActor(dealer).orElseThrow();
        BettingProgress betting = initialBettingProgress(players);
        return GameState.create(config, matchId + ":hand:1", GamePhase.SETUP, players, positions,
                Optional.of(players.get(actorSeat).getPlayer().getId()),
                List.of(), List.of(), betting);
    }

    private static void requireHumanCount(int humanCount) {
        if (humanCount < 1 || humanCount > GameConfig.SEAT_COUNT) {
            throw new IllegalArgumentException("Human count must be between one and six.");
        }
    }

    private BettingProgress initialBettingProgress(List<PlayerState> players) {
        Set<String> active = players.stream().filter(PlayerState::canAct)
                .map(state -> state.getPlayer().getId()).collect(Collectors.toSet());
        return new BettingProgress(config.getBigBlind(), config.getBigBlind(), active, active);
    }

    private List<PlayerState> createPlayers(String matchId, Set<Integer> humanSeats) {
        List<PlayerState> players = new ArrayList<>();
        for (int seat = 0; seat < config.getSeatCount(); seat++) {
            PlayerType type = humanSeats.contains(seat) ? PlayerType.HUMAN : PlayerType.BOT;
            Player player = new Player(matchId + ":player:" + seat, seat, type,
                    config.getStartingChips());
            players.add(new PlayerState(player, PlayerStatus.ACTIVE, List.of(), 0, 0));
        }
        return players;
    }

    /** Posts the two opening blinds and returns the players in physical seat order. */
    public static List<PlayerState> postBlinds(SeatOrder seats, HandPositions positions,
            GameConfig config) {
        List<PlayerState> players = new ArrayList<>(seats.playersBySeat());
        postBlind(players, positions.getSmallBlindSeat(), config.getSmallBlind());
        postBlind(players, positions.getBigBlindSeat(), config.getBigBlind());
        return List.copyOf(players);
    }

    private static void postBlind(List<PlayerState> players, int seat, long blind) {
        players.set(seat, PlayerState.postingBlind(players.get(seat).getPlayer(), blind));
    }
}
