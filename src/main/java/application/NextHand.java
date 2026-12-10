package application;

import domain.model.*;
import java.util.*;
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
        List<PlayerState> players = positions.postBlinds(seats, config);
        GameState readyToDeal = table(config, players, positions);
        return dealCards.apply(readyToDeal);
    }

    private SeatOrder fundedSeats(List<Player> roster) {
        List<PlayerState> players = new ArrayList<>();
        for (Player player : roster) {
            PlayerStatus status = player.getChipStack() == 0
                    ? PlayerStatus.ELIMINATED : PlayerStatus.ACTIVE;
            players.add(new PlayerState(player, status, List.of(), 0, 0));
        }
        return new SeatOrder(players);
    }

    private GameConfig fundedConfig(GameConfig config, List<Player> roster) {
        long total = roster.stream().mapToLong(Player::getChipStack).reduce(0, Math::addExact);
        return config.withTableTotal(total);
    }

    private GameState table(GameConfig config, List<PlayerState> players,
            HandPositions positions) {
        BettingProgress openingBets = openingBets(config, players);
        Optional<String> actor = firstPreflopActor(players, positions,
                openingBets.getPlayersToAct());
        HandContext hand = new HandContext(config, UUID.randomUUID().toString(), positions);
        return new GameState(hand, players, actor, openingBets);
    }

    private BettingProgress openingBets(GameConfig config, List<PlayerState> players) {
        long currentBet = initialBetTarget(config, players);
        Set<String> pending = pendingPlayers(players, currentBet);
        Set<String> allowedToRaise = pending.size() > 1 ? pending : Set.of();
        return new BettingProgress(currentBet, config.getBigBlind(), pending, allowedToRaise);
    }

    private long initialBetTarget(GameConfig config, List<PlayerState> players) {
        long postedMaximum = players.stream().mapToLong(PlayerState::getRoundContribution)
                .max().orElseThrow();
        return players.stream().filter(PlayerState::canAct).count() > 1
                ? Math.max(postedMaximum, config.getBigBlind()) : postedMaximum;
    }

    private Optional<String> firstPreflopActor(List<PlayerState> players,
            HandPositions positions, Set<String> pending) {
        if (pending.isEmpty()) {
            return Optional.empty();
        }
        int seat = new SeatOrder(players)
                .firstPreflopActor(positions.getDealerSeat()).orElseThrow();
        return Optional.of(players.get(seat).getPlayer().getId());
    }

    private Set<String> pendingPlayers(List<PlayerState> players, long currentBet) {
        List<PlayerState> active = players.stream().filter(PlayerState::canAct)
                .collect(Collectors.toList());
        if (active.size() == 1 && active.get(0).getRoundContribution() >= currentBet) {
            return Set.of();
        }
        return active.stream().map(player -> player.getPlayer().getId())
                .collect(Collectors.toSet());
    }
}
