package domain.model;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Applies bets/raises, including short all-ins, and passive actions; advances closed rounds.
 * The application records statistics after receiving an accepted result.
 */
public final class BettingEngine {
    private static final int BURN_CARD_COUNT = 1;
    private static final int FLOP_DEAL_COUNT = BURN_CARD_COUNT + GameConfig.FLOP_BOARD_SIZE;
    private static final int LATER_STREET_DEAL_COUNT = 2;

    /**
     * Advances PREFLOP/FLOP/TURN/RIVER by one street without accepting a player action.
     * Burns one card before each community-card street. New rounds reset round commitments,
     * preserve hand commitments and create decisions only if at least two players can act.
     * SHOWDOWN retains the river accounting and has no decisions, dealing or payouts.
     * @throws IllegalArgumentException for pending or unpaid active decisions,
     *         fewer than two participants or too few cards for the burn and deal
     * @throws UnsupportedOperationException for SETUP, SHOWDOWN or COMPLETION
     */
    public GameState advanceStreet(GameState before) {
        GamePhase next = before.getPhase().nextStreet();
        requireClosedRound(before);
        return next == GamePhase.SHOWDOWN ? toShowdown(before) : dealNextStreet(before, next);
    }

    private static GameState dealNextStreet(GameState before, GamePhase next) {
        int consumed = requiredCards(before, next);
        List<PlayerState> players = resetRound(before.getPlayerStates());
        Set<String> pending = nextStreetActors(players);
        GameConfig config = before.getConfig();
        String handId = before.getHandId();
        HandPositions positions = before.getPositions();
        Optional<String> firstActor = firstPostflopActor(before, players, pending);
        List<Card> boardAfterDeal = dealtBoard(before, consumed);
        List<Card> remainingDeck = before.getRemainingDeck();
        List<Card> deckAfterDeal = remainingDeck.subList(consumed, remainingDeck.size());
        BettingProgress openingBets =
                new BettingProgress(0, config.getBigBlind(), pending, pending);
        return GameState.create(config, handId, next, players, positions, firstActor,
                boardAfterDeal, deckAfterDeal, openingBets, before.getBettingHistory());
    }

    private static int requiredCards(GameState before, GamePhase next) {
        int consumed = next == GamePhase.FLOP ? FLOP_DEAL_COUNT : LATER_STREET_DEAL_COUNT;
        if (before.getRemainingDeck().size() < consumed) {
            throw new IllegalArgumentException(
                    "The deck must contain the burn card and all cards to deal.");
        }
        return consumed;
    }

    private static Set<String> nextStreetActors(List<PlayerState> players) {
        Set<String> pending = new HashSet<>();
        players.stream().filter(PlayerState::canAct)
                .forEach(player -> pending.add(player.getPlayer().getId()));
        if (pending.size() < 2) {
            pending.clear();
        }
        return pending;
    }

    private static Optional<String> firstPostflopActor(GameState before,
            List<PlayerState> players, Set<String> pending) {
        if (pending.isEmpty()) {
            return Optional.empty();
        }
        SeatOrder seats = new SeatOrder(players);
        int firstActorSeat = seats.firstPostflopActor(before.getDealerSeat()).orElseThrow();
        return Optional.of(players.get(firstActorSeat).getPlayer().getId());
    }

    private static List<Card> dealtBoard(GameState before, int consumed) {
        List<Card> board = new ArrayList<>(before.getCommunityCards());
        board.addAll(before.getRemainingDeck().subList(BURN_CARD_COUNT, consumed));
        return board;
    }

    private static void requireClosedRound(GameState before) {
        requireNoPendingDecisions(before);
        requireContestedHand(before);
        requireMatchedContributions(before);
    }

    private static void requireNoPendingDecisions(GameState before) {
        if (!before.getBettingProgress().getPlayersToAct().isEmpty()) {
            throw new IllegalArgumentException("Pending decisions must finish before advancing.");
        }
    }

    private static void requireContestedHand(GameState before) {
        if (before.getPlayerStates().stream().filter(PlayerState::isParticipating).count() < 2) {
            throw new IllegalArgumentException(
                    "An uncontested or empty hand cannot advance to another street.");
        }
    }

    private static void requireMatchedContributions(GameState before) {
        if (before.getPlayerStates().stream().filter(PlayerState::canAct)
                .anyMatch(player -> player.getRoundContribution() < before.getCurrentBet())) {
            throw new IllegalArgumentException("An active player still owes chips in this round.");
        }
    }

    private static List<PlayerState> resetRound(List<PlayerState> before) {
        List<PlayerState> players = new ArrayList<>();
        for (PlayerState player : before) {
            players.add(player.forNextStreet());
        }
        return players;
    }

    private static GameState toShowdown(GameState before) {
        return GameState.create(before.getConfig(), before.getHandId(), GamePhase.SHOWDOWN,
                before.getPlayerStates(), before.getPositions(), Optional.empty(),
                before.getCommunityCards(),
                before.getRemainingDeck(), new BettingProgress(before.getCurrentBet(),
                before.getLastFullRaiseSize(), Set.of(), Set.of()), before.getBettingHistory());
    }

    /**
     * Returns an immutable next state and accepted action without modifying the input.
     * With no pending decisions or only one participant, the next actor is absent.
     * Street advancement and pot settlement are separate operations, not performed here.
     * A call adds at most the available stack; exhausting it preserves CALL semantics.
     * Wagers use round targets; an undersized bet/raise must commit the entire stack.
     * @throws IllegalArgumentException for invalid inputs/targets, out-of-turn actions,
     *         a check while chips are owed or a zero-cost call
     * @throws UnsupportedOperationException for non-betting phases
     */
    public BettingResult apply(GameState before, ActionRequest request) {
        requireCurrentActor(before, request);
        requireBettingStreet(before);
        PlayerState actor = before.currentActor().orElseThrow();
        AcceptedAction accepted = new BettingDecision(before, actor).accept(request);
        return applyResolvedAction(before, actor, accepted);
    }

    /**
     * Folds an active departing player immediately, preserving another pending actor's turn.
     * Retains cards, stack and commitments. Already-all-in players remain eligible.
     * @throws IllegalArgumentException for an unknown/inactive player or an uncontested hand
     * @throws UnsupportedOperationException outside betting streets
     */
    public BettingResult foldDepartingPlayer(GameState before, String playerId) {
        requireBettingStreet(before);
        requireContestedHand(before);
        PlayerState departing = before.findPlayer(playerId)
                .filter(PlayerState::canAct).orElseThrow(() ->
                        new IllegalArgumentException("Departure requires an active player."));
        AcceptedAction fold = new BettingDecision(before, departing).accept(
                new ActionRequest(playerId, ActionType.FOLD));
        return applyResolvedAction(before, departing, fold);
    }

    private static BettingResult applyResolvedAction(GameState before, PlayerState actor,
            AcceptedAction accepted) {
        int seat = actor.getPlayer().getSeat();
        List<PlayerState> players = new ArrayList<>(before.getPlayerStates());
        players.set(seat, actor.afterAction(accepted));
        BettingProgress progress = new BettingRound(before, accepted).nextProgress(players);
        GameState after = GameState.create(before.getConfig(), before.getHandId(),
                before.getPhase(), players, before.getPositions(),
                nextActorAfter(before, players, progress, seat),
                before.getCommunityCards(), before.getRemainingDeck(), progress,
                before.getBettingHistory().after(accepted));
        return new BettingResult(after, accepted);
    }

    private static Optional<String> nextActorAfter(GameState before, List<PlayerState> players,
            BettingProgress progress, int seat) {
        return before.getCurrentActorId().filter(progress.getPlayersToAct()::contains)
                .or(() -> nextPendingActor(players, progress.getPlayersToAct(), seat));
    }

    /** Queries legal actions for the current actor without constructing a next state. */
    public LegalActions getLegalActions(GameState state) {
        if (state.getPhase().bettingStreet().isEmpty()) {
            return LegalActions.none();
        }
        return state.currentActor().map(actor -> new BettingDecision(state, actor).legalActions())
                .orElseGet(LegalActions::none);
    }

    private static void requireCurrentActor(GameState before, ActionRequest request) {
        if (before.getCurrentActorId().filter(request.getPlayerId()::equals).isEmpty()) {
            throw new IllegalArgumentException("Only the current actor may act.");
        }
    }

    private static void requireBettingStreet(GameState before) {
        if (before.getPhase().bettingStreet().isEmpty()) {
            throw new UnsupportedOperationException("Player actions require a betting street.");
        }
    }

    private static Optional<String> nextPendingActor(List<PlayerState> players, Set<String> pending,
            int seat) {
        for (int distance = 1; distance <= players.size(); distance++) {
            PlayerState candidate = players.get((seat + distance) % players.size());
            if (candidate.canAct() && pending.contains(candidate.getPlayer().getId())) {
                return Optional.of(candidate.getPlayer().getId());
            }
        }
        return Optional.empty();
    }
}
