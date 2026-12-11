package application;

import domain.model.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** Adapts accepted engine observations to pending per-player statistics. */
final class HandStatistics implements Consumer<AcceptedAction> {
    private final String handId;
    private final Map<String, PlayStats> players;
    private final Consumer<AcceptedAction> beforeRecord;

    // The registry is copied; its collectors are intentionally shared with their owner.
    HandStatistics(String handId, Map<String, PlayStats> players) {
        this(handId, players, action -> { });
    }

    HandStatistics(String handId, Map<String, PlayStats> players,
            Consumer<AcceptedAction> beforeRecord) {
        this.handId = handId;
        this.players = Map.copyOf(players);
        this.beforeRecord = beforeRecord;
    }

    HandStatistics(GameState state) {
        this(state, action -> { });
    }

    HandStatistics(GameState state, Consumer<AcceptedAction> beforeRecord) {
        this(state.getHandId(), startCollectors(state), beforeRecord);
    }

    private static Map<String, PlayStats> startCollectors(GameState state) {
        Map<String, PlayStats> collectors = new LinkedHashMap<>();
        String handId = state.getHandId();
        for (PlayerState seat : state.getPlayerStates()) {
            PlayStats stats = new PlayStats();
            boolean dealtIn = !seat.getHoleCards().isEmpty();
            stats.beginHand(handId, dealtIn);
            Player player = seat.getPlayer();
            collectors.put(player.getId(), stats);
        }
        return collectors;
    }

    @Override
    public void accept(AcceptedAction action) {
        if (!handId.equals(action.getHandId())) {
            throw new IllegalArgumentException("The observation belongs to another hand.");
        }
        String playerId = action.getPlayerId();
        if (!players.containsKey(playerId)) {
            throw new IllegalArgumentException("The observation requires a player in this hand.");
        }
        PlayStats collector = players.get(playerId);
        beforeRecord.accept(action);
        StatsAction observation = action.toStatsAction();
        collector.recordAction(observation);
    }

    MatchStatistics complete(GameState hand, Settlement paid, List<AcceptedAction> actions) {
        Set<String> preflopFolders = actions.stream()
                .filter(AcceptedAction::isPreflopFold)
                .map(AcceptedAction::getPlayerId)
                .collect(Collectors.toSet());
        long remainingPlayers = hand.getPlayerStates().stream()
                .filter(PlayerState::isParticipating)
                .count();
        boolean contested = remainingPlayers > 1;
        Map<String, PlayStats> completed = new LinkedHashMap<>();
        for (PlayerState seat : hand.getPlayerStates()) {
            Player player = seat.getPlayer();
            String playerId = player.getId();
            HandParticipation stage = participationFor(hand, seat, preflopFolders, contested);
            PlayStats statistics = completePlayer(playerId, stage, paid);
            completed.put(playerId, statistics);
        }
        return new MatchStatistics(completed);
    }

    private PlayStats completePlayer(String id, HandParticipation stage, Settlement paid) {
        PlayStats pending = players.get(id);
        PlayStats copy = pending.copy();
        long contestedPayout = paid.getContestedPayouts().get(id);
        long uncalledRefund = paid.getRefunds().get(id);
        copy.completeHand(handId, stage, contestedPayout, uncalledRefund);
        return copy;
    }

    private HandParticipation participationFor(GameState hand, PlayerState player,
            Set<String> preflopFolders, boolean contested) {
        boolean sawFlop = sawFlop(hand, player, preflopFolders);
        if (!contested || !player.isParticipating()) {
            return sawFlop ? HandParticipation.FLOP_WITHOUT_SHOWDOWN : HandParticipation.NO_FLOP;
        }
        if (!sawFlop) {
            throw new IllegalArgumentException("Showdown requires flop participation.");
        }
        return HandParticipation.SHOWDOWN;
    }

    private boolean sawFlop(GameState hand, PlayerState seat, Set<String> preflopFolders) {
        Player player = seat.getPlayer();
        String playerId = player.getId();
        if (hand.getCommunityCards().isEmpty()) {
            return false;
        }
        if (seat.getHoleCards().isEmpty()) {
            return false;
        }
        return !preflopFolders.contains(playerId);
    }
}
