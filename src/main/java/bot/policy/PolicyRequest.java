package bot.policy;

import bot.learning.OpponentBeliefs;
import domain.model.ActionType;
import domain.model.BettingStreet;
import domain.model.GamePhase;
import domain.model.GameView;
import domain.model.HandPositions;
import domain.model.LegalActions;
import domain.model.PlayerStatus;
import domain.model.PlayerType;
import domain.model.PlayerView;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** One filtered decision and its application-owned public call valuation. */
public final class PolicyRequest {
    private final GameView view;
    private final LegalActions legal;
    private final CallValue call;
    private final Map<String, OpponentBeliefs> opponents;
    private final PlayerView hero;
    private final BettingStreet street;

    public PolicyRequest(GameView view, LegalActions legal, CallValue call,
            Map<String, OpponentBeliefs> opponents) {
        this.view = view;
        this.legal = legal;
        this.call = call;
        GamePhase phase = view.getPhase();
        street = BettingStreet.valueOf(phase.name());
        hero = findViewer();
        requireActingBot();
        requireLegalOptions();
        requireCallScenario();
        requireOpponents(opponents);
        this.opponents = Map.copyOf(opponents);
    }

    private PlayerView findViewer() {
        Optional<PlayerView> viewer = findSeat(view.getViewerId());
        return viewer.orElseThrow();
    }

    private Optional<PlayerView> findSeat(String id) {
        for (PlayerView player : view.getPlayers()) {
            if (player.getId().equals(id)) {
                return Optional.of(player);
            }
        }
        return Optional.empty();
    }

    private void requireActingBot() {
        if (!isActingBot() || getParticipantCount() < 2) {
            throw new IllegalArgumentException(
                    "A contested betting decision requires its acting bot.");
        }
    }

    private boolean isActingBot() {
        if (hero.getType() != PlayerType.BOT || hero.getStatus() != PlayerStatus.ACTIVE) {
            return false;
        }

        Optional<String> currentActor = view.getCurrentActorId();
        String botId = hero.getId();
        return currentActor.filter(botId::equals).isPresent();
    }

    private void requireLegalOptions() {
        long stack = hero.getChipStack();
        long currentTarget = view.getCurrentBet();
        long roundContribution = hero.getRoundContribution();
        long unmatchedWager = currentTarget - roundContribution;
        long chipsOwed = Math.max(0, unmatchedWager);
        long cappedCallCost = Math.min(stack, chipsOwed);
        if (legal.getActions().isEmpty() || legal.getCallCost() != cappedCallCost) {
            throw new IllegalArgumentException(
                    "Supply this snapshot's authoritative legal options.");
        }
        legal.getWager().ifPresent(this::requireWager);
    }

    private void requireWager(LegalActions.Wager wager) {
        if (!matchesActingBot(wager)) {
            throw new IllegalArgumentException("Wager limits must belong to the acting bot.");
        }
    }

    private boolean matchesActingBot(LegalActions.Wager wager) {
        long currentTarget = view.getCurrentBet();
        ActionType type = currentTarget == 0 ? ActionType.BET : ActionType.RAISE;
        long maximumTarget = wager.getMaximumTarget();
        long roundContribution = hero.getRoundContribution();
        long remainingStack = hero.getChipStack();
        long allInTarget = roundContribution + remainingStack;
        if (maximumTarget != allInTarget) {
            return false;
        }
        if (wager.getType() != type) {
            return false;
        }
        Set<String> playersAllowedToRaise = view.getPlayersAllowedToRaise();
        String botId = hero.getId();
        return playersAllowedToRaise.contains(botId);
    }

    private void requireCallScenario() {
        long callCost = legal.getCallCost();
        call.riskedChips(callCost);
        long currentPot = view.getPot();
        long potAfterCall = currentPot + callCost;
        long refund = call.getCallRefund();
        long awardableChips = potAfterCall - refund;
        if (call.getEligiblePotAfterCall() > awardableChips) {
            throw new IllegalArgumentException("Eligible pots cannot exceed the public scenario.");
        }
    }

    private void requireOpponents(Map<String, OpponentBeliefs> beliefs) {
        for (String id : beliefs.keySet()) {
            if (!isOpponent(id)) {
                throw new IllegalArgumentException(
                        "Beliefs must identify other seats in this match.");
            }
        }
    }

    private boolean isOpponent(String id) {
        if (id.equals(hero.getId())) {
            return false;
        }
        Optional<PlayerView> otherSeat = findSeat(id);
        return otherSeat.isPresent();
    }

    public GameView getView() { return view; }
    public LegalActions getLegalActions() { return legal; }
    public CallValue getCallValue() { return call; }
    public Map<String, OpponentBeliefs> getOpponents() { return opponents; }
    public PlayerView getHero() { return hero; }
    public BettingStreet getStreet() { return street; }

    public int getParticipantCount() {
        long participants = view.getPlayers().stream().filter(this::isParticipating).count();
        return (int) participants;
    }

    private boolean isParticipating(PlayerView player) {
        PlayerStatus status = player.getStatus();
        return status == PlayerStatus.ACTIVE || status == PlayerStatus.ALL_IN;
    }

    public List<PlayerView> getActiveOpponents() {
        String heroId = hero.getId();
        List<PlayerView> active = new ArrayList<>();
        for (PlayerView player : view.getPlayers()) {
            if (player.getStatus() != PlayerStatus.ACTIVE) {
                continue;
            }
            if (!player.getId().equals(heroId)) {
                active.add(player);
            }
        }
        return List.copyOf(active);
    }

    /** Street-order position among players still able to respond; never uses private cards. */
    public boolean isInPosition() {
        Set<Integer> active = activeSeats();
        HandPositions positions = view.getPositions();
        int actorSeat = hero.getSeat();
        boolean preflop = street == BettingStreet.PREFLOP;
        return positions.isInPosition(actorSeat, active, preflop);
    }

    private Set<Integer> activeSeats() {
        return view.getPlayers().stream()
                .filter(player -> player.getStatus() == PlayerStatus.ACTIVE)
                .map(PlayerView::getSeat).collect(Collectors.toSet());
    }
}
