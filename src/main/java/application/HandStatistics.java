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
        for (PlayerState player : state.getPlayerStates()) {
            PlayStats stats = new PlayStats();
            boolean dealtIn = !player.getHoleCards().isEmpty();
            stats.beginHand(state.getHandId(), dealtIn);
            collectors.put(player.getPlayer().getId(), stats);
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
        collector.recordAction(action.toStatsAction());
    }

    MatchStatistics complete(GameState hand, Settlement paid, List<AcceptedAction> actions) {
        Set<String> preflopFolders = actions.stream()
                .filter(AcceptedAction::isPreflopFold)
                .map(AcceptedAction::getPlayerId).collect(Collectors.toSet());
        boolean contested = hand.getPlayerStates().stream()
                .filter(PlayerState::isParticipating).count() > 1;
        Map<String, PlayStats> completed = new LinkedHashMap<>();
        for (PlayerState player : hand.getPlayerStates()) {
            String id = player.getPlayer().getId();
            HandParticipation stage = participationFor(hand, player, preflopFolders, contested);
            PlayStats statistics = completePlayer(id, stage, paid);
            completed.put(id, statistics);
        }
        return new MatchStatistics(completed);
    }

    private PlayStats completePlayer(String id, HandParticipation stage, Settlement paid) {
        PlayStats copy = players.get(id).copy();
        long contestedPayout = paid.getContestedPayouts().get(id);
        long uncalledRefund = paid.getRefunds().get(id);
        copy.completeHand(handId, stage, contestedPayout, uncalledRefund);
        return copy;
    }

    private HandParticipation participationFor(GameState hand, PlayerState player,
            Set<String> preflopFolders, boolean contested) {
        String id = player.getPlayer().getId();
        boolean sawFlop = !hand.getCommunityCards().isEmpty() && !player.getHoleCards().isEmpty()
                && !preflopFolders.contains(id);
        if (!contested || !player.isParticipating()) {
            return sawFlop ? HandParticipation.FLOP_WITHOUT_SHOWDOWN : HandParticipation.NO_FLOP;
        }
        if (!sawFlop) {
            throw new IllegalArgumentException("Showdown requires flop participation.");
        }
        return HandParticipation.SHOWDOWN;
    }
}
