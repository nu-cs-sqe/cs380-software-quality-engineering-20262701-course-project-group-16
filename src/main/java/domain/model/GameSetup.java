package domain.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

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
        List<PlayerState> players = positions.postBlinds(seats, config);
        int actorSeat = seats.firstPreflopActor(dealer).orElseThrow();
        BettingProgress betting = initialBettingProgress(players);
        HandContext hand = new HandContext(config, matchId + ":hand:1", positions);
        String openingActorId = players.get(actorSeat).getPlayerId();
        return new GameState(hand, players, Optional.of(openingActorId), betting);
    }

    private void requireHumanCount(int humanCount) {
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
}
