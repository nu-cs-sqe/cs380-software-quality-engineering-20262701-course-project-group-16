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
            players.put(player.getId(), new PlayStats());
        }
        this.players = Map.copyOf(players);
    }

    MatchStatistics addHand(MatchStatistics hand) {
        Map<String, PlayStats> next = new LinkedHashMap<>();
        players.forEach((id, stats) -> next.put(id, stats.copy()));
        hand.players.forEach((id, handStats) -> {
            PlayStats previous = next.getOrDefault(id, new PlayStats());
            PlayStats combined = combine(previous, handStats);
            next.put(id, combined);
        });
        return new MatchStatistics(next);
    }

    private PlayStats combine(PlayStats previous, PlayStats hand) {
        CompletedStatistics priorTotals = previous.completedSnapshot();
        CompletedStatistics handDelta = hand.completedSnapshot();
        CompletedStatistics totals = priorTotals.addHand(handDelta);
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
