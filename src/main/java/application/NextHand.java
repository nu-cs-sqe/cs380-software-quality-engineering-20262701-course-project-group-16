package application;

import domain.model.BettingProgress;
import domain.model.GameConfig;
import domain.model.GamePhase;
import domain.model.GameSetup;
import domain.model.GameState;
import domain.model.HandPositions;
import domain.model.Player;
import domain.model.PlayerState;
import domain.model.PlayerStatus;
import domain.model.SeatOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/** Posts blinds and deals hands for the funded roster at the opening or rotated button. */
final class NextHand {
    private final UnaryOperator<GameState> dealCards;

    NextHand(UnaryOperator<GameState> dealCards) {
        this.dealCards = dealCards;
    }

    GameState dealOpeningRoster(GameState initial, List<Player> roster) {
        SeatOrder seats = fundedSeats(roster);
        GameConfig config = fundedConfig(initial.getConfig(), roster);
        return dealFundedRoster(config, seats, initial.getDealerSeat());
    }

    GameState dealNextRoster(GameState previous, List<Player> roster) {
        SeatOrder seats = fundedSeats(roster);
        int dealer = seats.nextDealerAfter(previous.getDealerSeat()).orElseThrow();
        GameConfig config = fundedConfig(previous.getConfig(), roster);
        return dealFundedRoster(config, seats, dealer);
    }

    private GameState dealFundedRoster(GameConfig config, SeatOrder seats, int dealer) {
        HandPositions positions = seats.positionsFor(dealer);
        List<PlayerState> players = GameSetup.postBlinds(seats, positions, config);
        GameState readyToDeal = table(config, players, positions);
        return dealCards.apply(readyToDeal);
    }

    private static SeatOrder fundedSeats(List<Player> roster) {
        List<PlayerState> players = new ArrayList<>();
        for (Player player : roster) {
            PlayerStatus status = player.getChipStack() == 0
                    ? PlayerStatus.ELIMINATED : PlayerStatus.ACTIVE;
            players.add(new PlayerState(player, status, List.of(), 0, 0));
        }
        return new SeatOrder(players);
    }

    private static GameConfig fundedConfig(GameConfig config, List<Player> roster) {
        long total = roster.stream().mapToLong(Player::getChipStack).reduce(0, Math::addExact);
        return config.withTableTotal(total);
    }

    private static GameState table(GameConfig config, List<PlayerState> players,
            HandPositions positions) {
        long currentBet = initialBetTarget(config, players);
        Set<String> pending = pendingPlayers(players, currentBet);
        Optional<String> actor = firstPreflopActor(players, positions, pending);
        String nextHandId = UUID.randomUUID().toString();
        long fullRaiseSize = config.getBigBlind();
        Set<String> playersAllowedToRaise = pending.size() > 1 ? pending : Set.of();
        BettingProgress openingBets =
                new BettingProgress(currentBet, fullRaiseSize, pending, playersAllowedToRaise);
        return GameState.create(config, nextHandId, GamePhase.SETUP,
                players, positions, actor, List.of(), List.of(), openingBets);
    }

    private static long initialBetTarget(GameConfig config, List<PlayerState> players) {
        long postedMaximum = players.stream().mapToLong(PlayerState::getRoundContribution)
                .max().orElseThrow();
        return players.stream().filter(PlayerState::canAct).count() > 1
                ? Math.max(postedMaximum, config.getBigBlind()) : postedMaximum;
    }

    private static Optional<String> firstPreflopActor(List<PlayerState> players,
            HandPositions positions, Set<String> pending) {
        if (pending.isEmpty()) {
            return Optional.empty();
        }
        int seat = new SeatOrder(players)
                .firstPreflopActor(positions.getDealerSeat()).orElseThrow();
        return Optional.of(players.get(seat).getPlayer().getId());
    }

    private static Set<String> pendingPlayers(List<PlayerState> players, long currentBet) {
        List<PlayerState> active = players.stream().filter(PlayerState::canAct)
                .collect(Collectors.toList());
        if (active.size() == 1 && active.get(0).getRoundContribution() >= currentBet) {
            return Set.of();
        }
        return active.stream().map(player -> player.getPlayer().getId())
                .collect(Collectors.toSet());
    }
}
