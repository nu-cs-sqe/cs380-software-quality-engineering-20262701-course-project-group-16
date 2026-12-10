package application;

import domain.model.AcceptedAction;
import domain.model.GameState;
import domain.model.PlayStats;
import domain.model.PlayerState;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/** Adapts accepted engine observations to pending per-player statistics. */
final class HandStatistics implements Consumer<AcceptedAction> {
    private final String handId;
    private final Map<String, PlayStats> players;

    // The registry is copied; its collectors are intentionally shared with their owner.
    HandStatistics(String handId, Map<String, PlayStats> players) {
        this.handId = handId;
        this.players = Map.copyOf(players);
    }

    HandStatistics(GameState state) {
        handId = state.getHandId();
        Map<String, PlayStats> collectors = new LinkedHashMap<>();
        for (PlayerState player : state.getPlayerStates()) {
            PlayStats stats = new PlayStats();
            stats.beginHand(handId, !player.getHoleCards().isEmpty());
            collectors.put(player.getPlayer().getId(), stats);
        }
        players = Map.copyOf(collectors);
    }

    @Override
    public void accept(AcceptedAction action) {
        if (!handId.equals(action.getHandId())) {
            throw new IllegalArgumentException("The observation belongs to another hand.");
        }
        if (!players.containsKey(action.getPlayerId())) {
            throw new IllegalArgumentException("The observation requires a player in this hand.");
        }
        players.get(action.getPlayerId()).recordAction(action.toStatsAction());
    }
}
