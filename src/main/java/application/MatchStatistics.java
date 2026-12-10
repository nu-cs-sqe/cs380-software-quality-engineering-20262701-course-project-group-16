package application;

import domain.model.AcceptedAction;
import domain.model.CompletedStatistics;
import domain.model.BettingStreet;
import domain.model.GameState;
import domain.model.HandParticipation;
import domain.model.PlayStats;
import domain.model.Player;
import domain.model.PlayerState;
import domain.model.ResolvedActionType;
import domain.model.Settlement;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Completed match totals. Each update prepares independent collectors before publication. */
final class MatchStatistics {
    private final Map<String, PlayStats> players;

    private MatchStatistics(Map<String, PlayStats> players) {
        this.players = Map.copyOf(players);
    }

    static MatchStatistics start(GameState state) {
        Map<String, PlayStats> players = new LinkedHashMap<>();
        for (Player player : state.getPlayers()) {
            players.put(player.getId(), new PlayStats());
        }
        return new MatchStatistics(players);
    }

    MatchStatistics complete(GameState hand, Settlement paid, List<AcceptedAction> actions) {
        MatchStatistics candidate = new MatchStatistics(prepareCollectors(hand));
        candidate.replayAcceptedActions(hand, actions);
        candidate.completePlayers(hand, paid, actions);
        return candidate;
    }

    private void replayAcceptedActions(GameState hand, List<AcceptedAction> actions) {
        HandStatistics recorder = new HandStatistics(hand.getHandId(), players);
        for (AcceptedAction action : actions) {
            recorder.record(action);
        }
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
                .filter(action -> action.getStreet() == BettingStreet.PREFLOP
                        && action.getType() == ResolvedActionType.FOLD)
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

    private static HandParticipation participationFor(GameState hand, PlayerState player,
            Set<String> preflopFolders, boolean contested) {
        boolean sawFlop = !hand.getCommunityCards().isEmpty() && !player.getHoleCards().isEmpty()
                && !preflopFolders.contains(player.getPlayer().getId());
        if (contested && player.isParticipating()) {
            if (!sawFlop) {
                throw new IllegalArgumentException("Showdown requires flop participation.");
            }
            return HandParticipation.SHOWDOWN;
        }
        return sawFlop ? HandParticipation.FLOP_WITHOUT_SHOWDOWN : HandParticipation.NO_FLOP;
    }

    MatchStatistics addHand(MatchStatistics hand) {
        Map<String, PlayStats> next = new LinkedHashMap<>();
        players.forEach((id, stats) -> next.put(id, stats.copy()));
        hand.players.forEach((id, stats) -> {
            PlayStats before = next.getOrDefault(id, new PlayStats());
            CompletedStatistics previousTotals = before.completedSnapshot();
            CompletedStatistics handTotals = stats.completedSnapshot();
            CompletedStatistics combinedTotals = previousTotals.addHand(handTotals);
            PlayStats updatedCollector = PlayStats.fromCompleted(combinedTotals);

            next.put(id, updatedCollector);
        });
        return new MatchStatistics(next);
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
