package domain.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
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
        requireHumanSeats(humanSeats);
        UUID matchIdentity = UUID.randomUUID();
        String matchId = matchIdentity.toString();
        List<PlayerState> seatedPlayers = createPlayers(matchId, humanSeats);
        SeatOrder seats = new SeatOrder(seatedPlayers);
        int seatCount = config.getSeatCount();
        int dealer = dealerRandom.nextInt(seatCount);
        HandPositions positions = seats.positionsFor(dealer);
        List<PlayerState> withBlinds = positions.postBlinds(seats, config);
        OptionalInt firstActor = seats.firstPreflopActor(dealer);
        int actorSeat = firstActor.orElseThrow();
        BettingProgress betting = initialBettingProgress(withBlinds);
        String handId = matchId + ":hand:1";
        HandContext hand = new HandContext(config, handId, positions);
        String openingActorId = withBlinds.get(actorSeat).getPlayerId();
        Optional<String> openingActor = Optional.of(openingActorId);
        return new GameState(hand, withBlinds, openingActor, betting);
    }

    private void requireHumanSeats(Set<Integer> humanSeats) {
        int humanCount = humanSeats.size();
        if (humanCount < 1 || humanCount > GameConfig.SEAT_COUNT) {
            throw new IllegalArgumentException("Human count must be between one and six.");
        }
        for (int seat : humanSeats) {
            if (!SeatOrder.isValidSeat(seat)) {
                throw new IllegalArgumentException("Choose a seat on this table.");
            }
        }
    }

    private BettingProgress initialBettingProgress(List<PlayerState> players) {
        Set<String> active = players.stream().filter(PlayerState::canAct)
                .map(PlayerState::getPlayerId).collect(Collectors.toSet());
        long openingTarget = config.getBigBlind();
        return new BettingProgress(openingTarget, openingTarget, active, active);
    }

    private List<PlayerState> createPlayers(String matchId, Set<Integer> humanSeats) {
        List<PlayerState> players = new ArrayList<>();
        for (int seat = 0; seat < config.getSeatCount(); seat++) {
            PlayerType type = humanSeats.contains(seat) ? PlayerType.HUMAN : PlayerType.BOT;
            String playerId = matchId + ":player:" + seat;
            long startingChips = config.getStartingChips();
            Player player = new Player(playerId, seat, type, startingChips);
            PlayerState uncommittedSeat = new PlayerState(
                    player, PlayerStatus.ACTIVE, List.of(), 0, 0);
            players.add(uncommittedSeat);
        }
        return players;
    }
}
