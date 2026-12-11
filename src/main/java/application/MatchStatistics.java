package application;

import domain.model.*;
import java.util.*;

/** Completed match totals. Each update prepares independent collectors before publication. */
final class MatchStatistics {
    private final Map<String, PlayStats> players;

    MatchStatistics(Map<String, PlayStats> players) {
        this.players = Map.copyOf(players);
    }

    MatchStatistics(GameState state) {
        Map<String, PlayStats> players = new LinkedHashMap<>();
        for (Player player : state.getPlayers()) {
            String playerId = player.getId();
            PlayStats totals = new PlayStats();
            players.put(playerId, totals);
        }
        this.players = Map.copyOf(players);
    }

    MatchStatistics addHand(MatchStatistics hand) {
        Map<String, PlayStats> updatedTotals = new LinkedHashMap<>();
        players.forEach((playerId, stats) -> {
            PlayStats copy = stats.copy();
            updatedTotals.put(playerId, copy);
        });
        hand.players.forEach((playerId, handStats) -> {
            PlayStats previous = updatedTotals.getOrDefault(playerId, new PlayStats());
            PlayStats combined = combine(previous, handStats);
            updatedTotals.put(playerId, combined);
        });
        return new MatchStatistics(updatedTotals);
    }

    private PlayStats combine(PlayStats previous, PlayStats hand) {
        CompletedStatistics priorTotals = previous.completedSnapshot();
        CompletedStatistics handDelta = hand.completedSnapshot();
        CompletedStatistics totals = priorTotals.addHand(handDelta);
        return PlayStats.fromCompleted(totals);
    }

    Map<String, CompletedStatistics> completedSnapshots() {
        Map<String, CompletedStatistics> snapshots = new LinkedHashMap<>();
        players.forEach((playerId, stats) -> {
            CompletedStatistics snapshot = stats.completedSnapshot();
            snapshots.put(playerId, snapshot);
        });
        return Map.copyOf(snapshots);
    }

    Map<String, StatisticsView> snapshot() {
        Map<String, StatisticsView> views = new LinkedHashMap<>();
        players.forEach((playerId, stats) -> {
            StatisticsView view = new StatisticsView(stats);
            views.put(playerId, view);
        });
        return Map.copyOf(views);
    }
}
