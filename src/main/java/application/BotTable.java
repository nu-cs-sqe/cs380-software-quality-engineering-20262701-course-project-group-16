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
        players = roster.stream()
                .map(Player::getId)
                .collect(Collectors.toUnmodifiableSet());
        models = seatBots(roster, previous);
    }

    private BotTable(BotTable before, PublicDecision event) {
        matchId = before.matchId;
        sequence = event.getSequence();
        players = before.players;
        models = before.modelsAfter(event);
    }

    static BotTable start(GameState state) {
        String matchId = UUID.randomUUID().toString();
        List<Player> roster = state.getPlayers();
        return new BotTable(matchId, 0, roster, Map.of());
    }

    BotTable reseat(GameState hand) {
        List<Player> roster = hand.getPlayers();
        return new BotTable(matchId, sequence, roster, models);
    }

    private Map<String, OpponentModel> seatBots(List<Player> roster,
            Map<String, OpponentModel> previous) {
        Map<String, OpponentModel> seated = new LinkedHashMap<>();
        for (Player player : roster) {
            if (player.getType() == PlayerType.BOT) {
                String botId = player.getId();
                OpponentModel model = seatModel(botId, previous);
                seated.put(botId, model);
            }
        }
        return Map.copyOf(seated);
    }

    private OpponentModel seatModel(String bot, Map<String, OpponentModel> previous) {
        Set<String> opponents = opponentsOf(bot);
        if (previous.containsKey(bot)) {
            OpponentModel model = previous.get(bot);
            return model.reseat(opponents);
        }
        return new OpponentModel(matchId, bot, opponents);
    }

    private Set<String> opponentsOf(String bot) {
        return players.stream().filter(id -> !id.equals(bot)).collect(Collectors.toSet());
    }

    BotTable after(AcceptedAction action, LegalActions before, boolean position) {
        long next = Math.incrementExact(sequence);
        DecisionContext context = decisionContext(action, before, position);
        PublicDecision observation = new PublicDecision(matchId, next, action, context,
                DecisionOrigin.PLAYER_CHOICE);
        return new BotTable(this, observation);
    }

    private DecisionContext decisionContext(AcceptedAction action, LegalActions legal,
            boolean inPosition) {
        Set<ResolvedActionType> choices = new HashSet<>();
        for (ActionType actionType : legal.getActions()) {
            String actionName = actionType.name();
            ResolvedActionType resolvedAction = ResolvedActionType.valueOf(actionName);
            choices.add(resolvedAction);
        }
        return new DecisionContext(action.getStreet(), choices, inPosition);
    }

    BotTable afterDeparture(AcceptedAction action) {
        long next = Math.incrementExact(sequence);
        PublicDecision observation = new PublicDecision(matchId, next, action,
                DecisionOrigin.DEPARTURE);
        return new BotTable(this, observation);
    }

    private Map<String, OpponentModel> modelsAfter(PublicDecision event) {
        Map<String, OpponentModel> updated = new LinkedHashMap<>();
        models.forEach((id, model) -> {
            OpponentModel learned = model.after(event);
            updated.put(id, learned);
        });
        return Map.copyOf(updated);
    }

    Map<String, OpponentBeliefs> snapshot(String bot) {
        if (!models.containsKey(bot)) {
            throw new IllegalArgumentException("Choose a bot in the current match.");
        }
        Map<String, OpponentBeliefs> beliefs = new LinkedHashMap<>();
        OpponentModel model = models.get(bot);
        for (String opponentId : opponentsOf(bot)) {
            OpponentBeliefs opponent = model.snapshot(opponentId);
            beliefs.put(opponentId, opponent);
        }
        return Map.copyOf(beliefs);
    }

    String getMatchId() { return matchId; }
}
