package application;

import bot.learning.DecisionContext;
import bot.learning.DecisionOrigin;
import bot.learning.OpponentBeliefs;
import bot.learning.OpponentModel;
import bot.learning.PublicDecision;
import domain.model.AcceptedAction;
import domain.model.GameState;
import domain.model.LegalActions;
import domain.model.Player;
import domain.model.PlayerType;
import domain.model.ResolvedActionType;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Owner-confined match models; successors prepare learning before session publication. */
final class BotTable {
    private final String matchId;
    private final long sequence;
    private final Set<String> players;
    private final Map<String, OpponentModel> models;

    private BotTable(String matchId, long sequence, Set<String> players,
            Map<String, OpponentModel> models) {
        this.matchId = matchId;
        this.sequence = sequence;
        this.players = Set.copyOf(players);
        this.models = Map.copyOf(models);
    }

    static BotTable start(GameState state) {
        return seatBots(UUID.randomUUID().toString(), 0, Map.of(), state.getPlayers());
    }

    BotTable reseat(GameState hand) {
        return seatBots(matchId, sequence, models, hand.getPlayers());
    }

    private static BotTable seatBots(String matchId, long sequence,
            Map<String, OpponentModel> previous, List<Player> roster) {
        Set<String> players = roster.stream().map(Player::getId).collect(Collectors.toSet());
        Map<String, OpponentModel> seated = new LinkedHashMap<>();
        for (Player player : roster) {
            if (player.getType() == PlayerType.BOT) {
                String id = player.getId();
                seated.put(id, seatModel(matchId, id, previous, opponentsOf(id, players)));
            }
        }
        return new BotTable(matchId, sequence, players, seated);
    }

    private static OpponentModel seatModel(String matchId, String bot,
            Map<String, OpponentModel> previous, Set<String> opponents) {
        return previous.containsKey(bot) ? previous.get(bot).reseat(opponents)
                : new OpponentModel(matchId, bot, opponents);
    }

    private static Set<String> opponentsOf(String bot, Set<String> players) {
        return players.stream().filter(id -> !id.equals(bot)).collect(Collectors.toSet());
    }

    BotTable after(AcceptedAction action, LegalActions before, boolean position) {
        long next = Math.incrementExact(sequence);
        Set<ResolvedActionType> choices = before.getActions().stream()
                .map(type -> ResolvedActionType.valueOf(type.name())).collect(Collectors.toSet());
        DecisionContext context = new DecisionContext(action.getStreet(), choices, position);
        return after(new PublicDecision(matchId, next, action, context,
                DecisionOrigin.PLAYER_CHOICE));
    }

    BotTable afterDeparture(AcceptedAction action) {
        return after(new PublicDecision(matchId, Math.incrementExact(sequence), action,
                DecisionOrigin.DEPARTURE));
    }

    private BotTable after(PublicDecision event) {
        Map<String, OpponentModel> updated = new LinkedHashMap<>();
        models.forEach((id, model) -> updated.put(id, model.after(event)));
        return new BotTable(matchId, event.getSequence(), players, updated);
    }

    Map<String, OpponentBeliefs> snapshot(String bot) {
        if (!models.containsKey(bot)) {
            throw new IllegalArgumentException("Choose a bot in the current match.");
        }
        Map<String, OpponentBeliefs> result = new LinkedHashMap<>();
        OpponentModel model = models.get(bot);
        opponentsOf(bot, players).forEach(id -> result.put(id, model.snapshot(id)));
        return Map.copyOf(result);
    }

    String getMatchId() { return matchId; }

    boolean matches(String match) { return matchId.equals(match); }
}
