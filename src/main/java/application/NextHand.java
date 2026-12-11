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
        int openingDealer = initial.getDealerSeat();
        return dealFundedRoster(config, seats, openingDealer);
    }

    GameState dealNextRoster(GameState previous, List<Player> roster) {
        SeatOrder seats = fundedSeats(roster);
        int previousDealer = previous.getDealerSeat();
        int dealer = seats.nextDealerAfter(previousDealer).orElseThrow();
        GameConfig config = fundedConfig(previous.getConfig(), roster);
        return dealFundedRoster(config, seats, dealer);
    }

    private GameState dealFundedRoster(GameConfig config, SeatOrder seats, int dealer) {
        HandPositions positions = seats.positionsFor(dealer);
        List<PlayerState> players = positions.postBlinds(seats, config);
        GameState readyToDeal = handBeforeDeal(config, players, positions);
        return dealCards.apply(readyToDeal);
    }

    private SeatOrder fundedSeats(List<Player> roster) {
        List<PlayerState> players = new ArrayList<>();
        for (Player player : roster) {
            PlayerStatus status = player.getChipStack() == 0
                    ? PlayerStatus.ELIMINATED : PlayerStatus.ACTIVE;
            PlayerState fundedSeat = new PlayerState(player, status, List.of(), 0, 0);
            players.add(fundedSeat);
        }
        return new SeatOrder(players);
    }

    private GameConfig fundedConfig(GameConfig config, List<Player> roster) {
        long fundedTotal = 0;
        for (Player player : roster) {
            long stack = player.getChipStack();
            fundedTotal = Math.addExact(fundedTotal, stack);
        }
        return config.withTableTotal(fundedTotal);
    }

    private GameState handBeforeDeal(GameConfig config, List<PlayerState> players,
            HandPositions positions) {
        BettingProgress openingBets = openingBets(config, players);
        Set<String> pending = openingBets.getPlayersToAct();
        Optional<String> actor = firstPreflopActor(players, positions, pending);
        String handId = UUID.randomUUID().toString();
        HandContext hand = new HandContext(config, handId, positions);
        return new GameState(hand, players, actor, openingBets);
    }

    private BettingProgress openingBets(GameConfig config, List<PlayerState> players) {
        long currentBet = initialBetTarget(config, players);
        Set<String> pending = pendingPlayers(players, currentBet);
        Set<String> allowedToRaise = pending.size() > 1 ? pending : Set.of();
        return new BettingProgress(currentBet, config.getBigBlind(), pending, allowedToRaise);
    }

    private long initialBetTarget(GameConfig config, List<PlayerState> players) {
        OptionalLong highestBlindPosted = players.stream()
                .mapToLong(PlayerState::getRoundContribution)
                .max();
        long postedMaximum = highestBlindPosted.orElseThrow();
        long playersWhoCanAct = players.stream().filter(PlayerState::canAct).count();
        if (playersWhoCanAct <= 1) {
            return postedMaximum;
        }
        return Math.max(postedMaximum, config.getBigBlind());
    }

    private Optional<String> firstPreflopActor(List<PlayerState> players,
            HandPositions positions, Set<String> pending) {
        if (pending.isEmpty()) {
            return Optional.empty();
        }
        SeatOrder seats = new SeatOrder(players);
        int dealer = positions.getDealerSeat();
        int seat = seats.firstPreflopActor(dealer).orElseThrow();
        PlayerState actingSeat = players.get(seat);
        Player actor = actingSeat.getPlayer();
        return Optional.of(actor.getId());
    }

    private Set<String> pendingPlayers(List<PlayerState> players, long currentBet) {
        List<PlayerState> active = players.stream().filter(PlayerState::canAct)
                .collect(Collectors.toList());
        if (lonePlayerHasMatchedBet(active, currentBet)) {
            return Set.of();
        }
        Set<String> pending = new HashSet<>();
        for (PlayerState seat : active) {
            Player player = seat.getPlayer();
            pending.add(player.getId());
        }
        return pending;
    }

    private boolean lonePlayerHasMatchedBet(List<PlayerState> active, long currentBet) {
        if (active.size() != 1) {
            return false;
        }
        PlayerState lonePlayer = active.get(0);
        long posted = lonePlayer.getRoundContribution();
        return posted >= currentBet;
    }
}
