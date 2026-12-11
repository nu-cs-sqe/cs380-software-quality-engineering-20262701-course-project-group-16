package domain.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Applies bets/raises, including short all-ins, and passive actions; advances closed rounds.
 * The application records statistics after receiving an accepted result.
 */
public final class BettingEngine {
    private static final int BURN_CARD_COUNT = 1;
    private static final int FLOP_DEAL_COUNT = BURN_CARD_COUNT + GameConfig.FLOP_BOARD_SIZE;
    private static final int LATER_STREET_DEAL_COUNT = BURN_CARD_COUNT + 1;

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
        GamePhase current = before.getPhase();
        GamePhase next = current.nextStreet();
        requireClosedRound(before);
        if (next == GamePhase.SHOWDOWN) {
            return toShowdown(before);
        }
        return dealNextStreet(before, next);
    }

    private GameState dealNextStreet(GameState before, GamePhase next) {
        BoardState board = dealBoard(before, next);
        List<PlayerState> oldRoundPlayers = before.getPlayerStates();
        List<PlayerState> players = resetRound(oldRoundPlayers);
        RoundState round = openRound(before, next, players);
        return before.afterStreetDeal(players, board, round);
    }

    private BoardState dealBoard(GameState before, GamePhase next) {
        int consumed = requiredCards(before, next);
        List<Card> deck = before.getRemainingDeck();
        List<Card> board = new ArrayList<>(before.getCommunityCards());
        List<Card> dealtCards = deck.subList(BURN_CARD_COUNT, consumed);
        board.addAll(dealtCards);
        List<Card> undealt = deck.subList(consumed, deck.size());
        return new BoardState(board, undealt);
    }

    private RoundState openRound(GameState before, GamePhase next, List<PlayerState> players) {
        Set<String> pending = nextStreetActors(players);
        int dealerSeat = before.getDealerSeat();
        Optional<String> firstActor = firstPostflopActor(dealerSeat, players, pending);
        GameConfig config = before.getConfig();
        long bigBlind = config.getBigBlind();
        BettingProgress betting = new BettingProgress(0, bigBlind, pending, pending);
        return new RoundState(next, firstActor, betting);
    }

    private int requiredCards(GameState before, GamePhase next) {
        int consumed = next == GamePhase.FLOP ? FLOP_DEAL_COUNT : LATER_STREET_DEAL_COUNT;
        List<Card> undealt = before.getRemainingDeck();
        if (undealt.size() < consumed) {
            throw new IllegalArgumentException(
                    "The deck must contain the burn card and all cards to deal.");
        }
        return consumed;
    }

    private Set<String> nextStreetActors(List<PlayerState> players) {
        Set<String> active = players.stream().filter(PlayerState::canAct)
                .map(PlayerState::getPlayerId).collect(Collectors.toSet());
        return active.size() < 2 ? Set.of() : active;
    }

    private Optional<String> firstPostflopActor(int dealerSeat, List<PlayerState> players,
            Set<String> pending) {
        if (pending.isEmpty()) {
            return Optional.empty();
        }
        SeatOrder seats = new SeatOrder(players);
        OptionalInt firstActorSeat = seats.firstPostflopActor(dealerSeat);
        int firstSeat = firstActorSeat.orElseThrow();
        PlayerState firstActor = players.get(firstSeat);
        return Optional.of(firstActor.getPlayerId());
    }

    private void requireClosedRound(GameState before) {
        requireNoPendingDecisions(before);
        requireContestedHand(before);
        requireMatchedContributions(before);
    }

    private void requireNoPendingDecisions(GameState before) {
        BettingProgress progress = before.getBettingProgress();
        Set<String> pending = progress.getPlayersToAct();
        if (!pending.isEmpty()) {
            throw new IllegalArgumentException("Pending decisions must finish before advancing.");
        }
    }

    private void requireContestedHand(GameState before) {
        List<PlayerState> seats = before.getPlayerStates();
        long contenders = seats.stream().filter(PlayerState::isParticipating).count();
        if (contenders < 2) {
            throw new IllegalArgumentException(
                    "An uncontested or empty hand cannot advance to another street.");
        }
    }

    private void requireMatchedContributions(GameState before) {
        long currentTarget = before.getCurrentBet();
        for (PlayerState player : before.getPlayerStates()) {
            if (!player.canAct()) {
                continue;
            }
            long contribution = player.getRoundContribution();
            if (contribution < currentTarget) {
                throw new IllegalArgumentException(
                        "An active player still owes chips in this round.");
            }
        }
    }

    private List<PlayerState> resetRound(List<PlayerState> before) {
        List<PlayerState> players = new ArrayList<>();
        for (PlayerState player : before) {
            PlayerState reset = player.forNextStreet();
            players.add(reset);
        }
        return players;
    }

    private GameState toShowdown(GameState before) {
        long riverTarget = before.getCurrentBet();
        long fullRaiseSize = before.getLastFullRaiseSize();
        BettingProgress closed =
                new BettingProgress(riverTarget, fullRaiseSize, Set.of(), Set.of());
        RoundState showdown = new RoundState(GamePhase.SHOWDOWN, Optional.empty(), closed);
        List<PlayerState> players = before.getPlayerStates();
        BettingHistory history = before.getBettingHistory();
        return before.afterBetting(players, showdown, history);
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
        BettingDecision decision = new BettingDecision(before, actor);
        AcceptedAction accepted = decision.accept(request);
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
        PlayerState departing = requireActiveDeparture(before, playerId);
        BettingDecision decision = new BettingDecision(before, departing);
        ActionRequest leave = new ActionRequest(playerId, ActionType.FOLD);
        AcceptedAction fold = decision.accept(leave);
        return applyResolvedAction(before, departing, fold);
    }

    private PlayerState requireActiveDeparture(GameState before, String playerId) {
        Optional<PlayerState> seat = before.findPlayer(playerId);
        Optional<PlayerState> active = seat.filter(PlayerState::canAct);
        return active.orElseThrow(() ->
                new IllegalArgumentException("Departure requires an active player."));
    }

    private BettingResult applyResolvedAction(GameState before, PlayerState actor,
            AcceptedAction accepted) {
        int seat = actor.getPlayer().getSeat();
        List<PlayerState> players = new ArrayList<>(before.getPlayerStates());
        PlayerState updatedActor = actor.afterAction(accepted);
        players.set(seat, updatedActor);
        BettingRound betting = new BettingRound(before, accepted);
        RoundState round = betting.afterAction(players, seat);
        BettingHistory previousHistory = before.getBettingHistory();
        BettingHistory history = previousHistory.after(accepted);
        GameState after = before.afterBetting(players, round, history);
        return new BettingResult(after, accepted);
    }

    /** Queries legal actions for the current actor without constructing a next state. */
    public LegalActions getLegalActions(GameState state) {
        if (state.getPhase().bettingStreet().isEmpty()) {
            return LegalActions.none();
        }
        Optional<PlayerState> actor = state.currentActor();
        if (actor.isEmpty()) {
            return LegalActions.none();
        }
        BettingDecision decision = new BettingDecision(state, actor.orElseThrow());
        return decision.legalActions();
    }

    private void requireCurrentActor(GameState before, ActionRequest request) {
        Optional<String> currentActor = before.getCurrentActorId();
        String requestedPlayerId = request.getPlayerId();
        if (currentActor.filter(requestedPlayerId::equals).isEmpty()) {
            throw new IllegalArgumentException("Only the current actor may act.");
        }
    }

    private void requireBettingStreet(GameState before) {
        if (before.getPhase().bettingStreet().isEmpty()) {
            throw new UnsupportedOperationException("Player actions require a betting street.");
        }
    }
}
