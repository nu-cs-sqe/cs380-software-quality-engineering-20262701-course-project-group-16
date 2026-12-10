package application;

import domain.model.*;
import java.util.*;
import java.util.stream.Collectors;

/** Completed match totals. Each update prepares independent collectors before publication. */
final class MatchStatistics {
    private final Map<String, PlayStats> players;

    private MatchStatistics(Map<String, PlayStats> players) {
        this.players = Map.copyOf(players);
    }

    MatchStatistics(GameState state) {
        Map<String, PlayStats> players = new LinkedHashMap<>();
        for (Player player : state.getPlayers()) {
            players.put(player.getId(), new PlayStats());
        }
        this.players = Map.copyOf(players);
    }

    MatchStatistics complete(GameState hand, Settlement paid, List<AcceptedAction> actions) {
        MatchStatistics candidate = new MatchStatistics(prepareCollectors(hand));
        candidate.replayAcceptedActions(hand, actions);
        candidate.completePlayers(hand, paid, actions);
        return candidate;
    }

    private void replayAcceptedActions(GameState hand, List<AcceptedAction> actions) {
        HandStatistics recorder = new HandStatistics(hand.getHandId(), players);
        actions.forEach(recorder);
    }

    private Map<String, PlayStats> prepareCollectors(GameState hand) {
        Map<String, PlayStats> next = new LinkedHashMap<>();
        for (PlayerState player : hand.getPlayerStates()) {
            String id = player.getPlayer().getId();
            PlayStats copy = players.get(id).copy();
            copy.beginHand(hand.getHandId(), !player.getHoleCards().isEmpty());
            next.put(id, copy);
        }
        return next;
    }

    private void completePlayers(GameState hand, Settlement paid, List<AcceptedAction> actions) {
        Set<String> preflopFolders = actions.stream()
                .filter(AcceptedAction::isPreflopFold)
                .map(AcceptedAction::getPlayerId).collect(Collectors.toSet());
        boolean contested = hand.getPlayerStates().stream()
                .filter(PlayerState::isParticipating).count() > 1;
        String handId = hand.getHandId();
        for (PlayerState player : hand.getPlayerStates()) {
            String id = player.getPlayer().getId();
            HandParticipation stage = participationFor(hand, player, preflopFolders, contested);
            PlayStats collector = players.get(id);
            long contestedPayout = paid.getContestedPayouts().get(id);
            long uncalledRefund = paid.getRefunds().get(id);
            collector.completeHand(handId, stage, contestedPayout, uncalledRefund);
        }
    }

    private HandParticipation participationFor(GameState hand, PlayerState player,
            Set<String> preflopFolders, boolean contested) {
        boolean sawFlop = !hand.getCommunityCards().isEmpty() && !player.getHoleCards().isEmpty()
                && !preflopFolders.contains(player.getPlayer().getId());
        if (!contested || !player.isParticipating()) {
            return sawFlop ? HandParticipation.FLOP_WITHOUT_SHOWDOWN : HandParticipation.NO_FLOP;
        }
        if (!sawFlop) {
            throw new IllegalArgumentException("Showdown requires flop participation.");
        }
        return HandParticipation.SHOWDOWN;
    }

    MatchStatistics addHand(MatchStatistics hand) {
        Map<String, PlayStats> next = new LinkedHashMap<>();
        players.forEach((id, stats) -> next.put(id, stats.copy()));
        hand.players.forEach((id, stats) ->
                next.put(id, combine(next.getOrDefault(id, new PlayStats()), stats)));
        return new MatchStatistics(next);
    }

    private PlayStats combine(PlayStats previous, PlayStats hand) {
        CompletedStatistics totals = previous.completedSnapshot().addHand(hand.completedSnapshot());
        return PlayStats.fromCompleted(totals);
    }

    Map<String, CompletedStatistics> completedSnapshots() {
        Map<String, CompletedStatistics> snapshots = new LinkedHashMap<>();
        players.forEach((id, stats) -> snapshots.put(id, stats.completedSnapshot()));
        return Map.copyOf(snapshots);
    }

    Map<String, StatisticsView> snapshot() {
        Map<String, StatisticsView> views = new LinkedHashMap<>();
        players.forEach((id, stats) -> views.put(id, new StatisticsView(stats)));
        return Map.copyOf(views);
    }
}
