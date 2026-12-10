package application;

import bot.learning.*;
import domain.model.*;
import java.util.*;
import java.util.stream.Collectors;

/** Owner-confined match models; successors prepare learning before session publication. */
final class BotTable {
    private final String matchId;
    private final long sequence;
    private final Set<String> players;
    private final Map<String, OpponentModel> models;

    private BotTable(String matchId, long sequence, List<Player> roster,
            Map<String, OpponentModel> previous) {
        this.matchId = matchId;
        this.sequence = sequence;
        players = roster.stream().map(Player::getId).collect(Collectors.toUnmodifiableSet());
        models = seatBots(roster, previous);
    }

    private BotTable(BotTable before, PublicDecision event) {
        matchId = before.matchId;
        sequence = event.getSequence();
        players = before.players;
        models = before.modelsAfter(event);
    }

    static BotTable start(GameState state) {
        return new BotTable(UUID.randomUUID().toString(), 0, state.getPlayers(), Map.of());
    }

    BotTable reseat(GameState hand) {
        return new BotTable(matchId, sequence, hand.getPlayers(), models);
    }

    private Map<String, OpponentModel> seatBots(List<Player> roster,
            Map<String, OpponentModel> previous) {
        Map<String, OpponentModel> seated = new LinkedHashMap<>();
        for (Player player : roster) {
            if (player.getType() == PlayerType.BOT) {
                String id = player.getId();
                seated.put(id, seatModel(id, previous));
            }
        }
        return Map.copyOf(seated);
    }

    private OpponentModel seatModel(String bot, Map<String, OpponentModel> previous) {
        Set<String> opponents = opponentsOf(bot);
        return previous.containsKey(bot) ? previous.get(bot).reseat(opponents)
                : new OpponentModel(matchId, bot, opponents);
    }

    private Set<String> opponentsOf(String bot) {
        return players.stream().filter(id -> !id.equals(bot)).collect(Collectors.toSet());
    }

    BotTable after(AcceptedAction action, LegalActions before, boolean position) {
        long next = Math.incrementExact(sequence);
        Set<ResolvedActionType> choices = before.getActions().stream()
                .map(type -> ResolvedActionType.valueOf(type.name())).collect(Collectors.toSet());
        DecisionContext context = new DecisionContext(action.getStreet(), choices, position);
        return new BotTable(this, new PublicDecision(matchId, next, action, context,
                DecisionOrigin.PLAYER_CHOICE));
    }

    BotTable afterDeparture(AcceptedAction action) {
        return new BotTable(this, new PublicDecision(matchId, Math.incrementExact(sequence), action,
                DecisionOrigin.DEPARTURE));
    }

    private Map<String, OpponentModel> modelsAfter(PublicDecision event) {
        Map<String, OpponentModel> updated = new LinkedHashMap<>();
        models.forEach((id, model) -> updated.put(id, model.after(event)));
        return Map.copyOf(updated);
    }

    Map<String, OpponentBeliefs> snapshot(String bot) {
        if (!models.containsKey(bot)) {
            throw new IllegalArgumentException("Choose a bot in the current match.");
        }
        Map<String, OpponentBeliefs> result = new LinkedHashMap<>();
        OpponentModel model = models.get(bot);
        opponentsOf(bot).forEach(id -> result.put(id, model.snapshot(id)));
        return Map.copyOf(result);
    }

    String getMatchId() { return matchId; }
}
