package domain.model;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Immutable internal hand snapshot. Only the engine receives this object: interfaces and bots
 * receive viewFor(playerId). Chip transfers, legality checks and phase transitions belong to
 * engine operations which construct the next snapshot.
 */
public final class GameState {
    private final HandContext hand;
    private final List<PlayerState> players;
    private final BoardState board;
    private final RoundState round;
    private final BettingHistory history;

    /** Starts a hand before hole cards are dealt. */
    public GameState(HandContext hand, List<PlayerState> players, Optional<String> openingActor,
            BettingProgress openingBets) {
        this(hand, players, new BoardState(List.of(), List.of()),
                new RoundState(GamePhase.SETUP, openingActor, openingBets), new BettingHistory());
    }

    /** All six seats persist after elimination. Contributions hold unawarded chips only. */
    public GameState(HandContext hand, List<PlayerState> players, BoardState board,
            RoundState round, BettingHistory history) {
        this.hand = hand;
        SeatOrder seats = new SeatOrder(players);
        this.players = seats.playersBySeat();
        this.board = board;
        this.round = round;
        this.history = history;
        validateSnapshot(seats);
    }

    public GameState afterInitialDeal(List<PlayerState> dealtPlayers, List<Card> remainingDeck) {
        BoardState dealtBoard = new BoardState(board.communityCards(), remainingDeck);
        RoundState preflop = new RoundState(GamePhase.PREFLOP, round.actor(), round.betting());
        return new GameState(hand, dealtPlayers, dealtBoard, preflop, new BettingHistory());
    }

    GameState afterStreetDeal(List<PlayerState> players, BoardState dealtBoard, RoundState next) {
        return new GameState(hand, players, dealtBoard, next, history);
    }

    GameState afterBetting(List<PlayerState> players, RoundState next, BettingHistory history) {
        return new GameState(hand, players, board, next, history);
    }

    private void validateSnapshot(SeatOrder seats) {
        validatePositions(seats);
        validateCards();
        validateChipTotal();
        validateBetting();
        validateHistory();
    }

    public BettingHistory getBettingHistory() {
        return history;
    }

    private void validateHistory() {
        validateRaiseCount();
        Optional<String> aggressorId = history.getFinalPreflopAggressorId();
        if (aggressorId.isEmpty()) {
            return;
        }
        requireHistoryAfterDealing();
        PlayerState aggressor = requireAggressorInHand(aggressorId.orElseThrow());
        validateContinuationBet(aggressor);
    }

    private void validateRaiseCount() {
        // Each raise increases the preflop target by at least one chip above the big blind.
        GameConfig config = getConfig();
        long maximumRaises = Math.max(0, config.getInitialTotalChips() - config.getBigBlind());
        if (history.getPreflopRaiseCount() > maximumRaises) {
            throw new IllegalArgumentException("Preflop raise count exceeds the match chip limit.");
        }
    }

    private void requireHistoryAfterDealing() {
        if (getPhase() == GamePhase.SETUP) {
            throw new IllegalArgumentException("Betting history cannot precede dealing.");
        }
    }

    private PlayerState requireAggressorInHand(String playerId) {
        PlayerState aggressor = findPlayer(playerId).orElseThrow(() ->
                new IllegalArgumentException("Unknown preflop aggressor."));
        if (getPhase() != GamePhase.COMPLETION && !aggressor.isDealtSeat()) {
            throw new IllegalArgumentException(
                    "An undealt seat did not participate in this hand.");
        }
        return aggressor;
    }

    private void validateContinuationBet(PlayerState aggressor) {
        if (history.getFlopCBetAmount().isEmpty()) {
            return;
        }
        long amount = history.getFlopCBetAmount().orElseThrow();
        GamePhase phase = getPhase();
        boolean exceedsFlopBet = phase == GamePhase.FLOP
                && aggressor.getRoundContribution() < amount;
        boolean exceedsCommitment = phase != GamePhase.COMPLETION
                && aggressor.getHandContribution() < amount;
        if (phase == GamePhase.PREFLOP || exceedsFlopBet || exceedsCommitment) {
            throw new IllegalArgumentException(
                    "The recorded flop c-bet is inconsistent with this hand.");
        }
    }

    private void validatePositions(SeatOrder seats) {
        if (getPhase() == GamePhase.COMPLETION) {
            return; // Last hand's positions remain historical after elimination and payout.
        }
        HandPositions expected = expectedPositions(seats);
        if (getPositions().getSmallBlindSeat() != expected.getSmallBlindSeat()
                || getPositions().getBigBlindSeat() != expected.getBigBlindSeat()) {
            throw new IllegalArgumentException(
                "Positions must follow clockwise and heads-up rules.");
        }
    }

    private HandPositions expectedPositions(SeatOrder seats) {
        try {
            return seats.positionsFor(getPositions().getDealerSeat());
        } catch (IllegalStateException exception) {
            throw new IllegalArgumentException(
                "An unfinished hand requires two remaining players.", exception);
        }
    }

    private void validateCards() {
        requireBoardSizeForPhase();
        players.forEach(this::requireHoleCardsForPhase);
        requireDistinctHoleCards();
    }

    private void requireDistinctHoleCards() {
        List<Card> holes = players.stream().flatMap(player -> player.getHoleCards().stream())
                .collect(Collectors.toList());
        boolean repeatedInHands = new HashSet<>(holes).size() != holes.size();
        if (repeatedInHands || holes.stream().anyMatch(board::contains)) {
            throw new IllegalArgumentException("A physical card cannot occur in two locations.");
        }
    }

    private void requireBoardSizeForPhase() {
        if (!getPhase().acceptsBoardSize(board.communityCards().size())) {
            throw new IllegalArgumentException("Community card count does not match the phase.");
        }
    }

    private void requireHoleCardsForPhase(PlayerState player) {
        List<Card> cards = player.getHoleCards();
        if (hasInvalidHoleCards(player, cards)) {
            throw new IllegalArgumentException("Hole cards must match setup or dealt-hand status.");
        }
    }

    private boolean hasInvalidHoleCards(PlayerState player, List<Card> cards) {
        if (getPhase() == GamePhase.SETUP) {
            return !cards.isEmpty();
        }
        return getPhase() != GamePhase.COMPLETION && player.isDealtSeat()
                && cards.size() != GameConfig.HOLE_CARDS_PER_PLAYER;
    }

    private void validateBetting() {
        validateBettingAmounts();
        validateDecisionPlayers();
        requireAwardedPotAtCompletion();
    }

    private void validateBettingAmounts() {
        long maximum = players.stream().mapToLong(PlayerState::getRoundContribution)
                .max().orElseThrow();
        boolean validTarget = getCurrentBet() == maximum || hasShortBlindTarget(maximum);
        boolean validRaise = getLastFullRaiseSize() >= getConfig().getBigBlind();
        if (!validTarget || !validRaise) {
            throw new IllegalArgumentException("Current bet or last full raise is inconsistent.");
        }
    }

    private void validateDecisionPlayers() {
        Set<String> active = players.stream().filter(PlayerState::canAct)
                .map(PlayerState::getPlayerId).collect(Collectors.toSet());
        if (!round.betting().onlyActivePlayersHaveDecisions(active)) {
            throw new IllegalArgumentException(
                    "Only active players may have pending decisions or raise rights.");
        }
    }

    private void requireAwardedPotAtCompletion() {
        if (getPhase() == GamePhase.COMPLETION && getPot() != 0) {
            throw new IllegalArgumentException(
                "Completed hands must have awarded all committed chips.");
        }
    }

    private boolean hasShortBlindTarget(long maximum) {
        PlayerState bigBlind = players.get(getPositions().getBigBlindSeat());
        long blindAmount = getConfig().getBigBlind();
        boolean beforeFlop = getPhase() == GamePhase.SETUP || getPhase() == GamePhase.PREFLOP;
        boolean unraised = history.getFinalPreflopAggressorId().isEmpty();
        boolean shortBlind = bigBlind.getStatus() == PlayerStatus.ALL_IN && maximum < blindAmount;
        return beforeFlop && unraised && shortBlind && getCurrentBet() == blindAmount;
    }

    private void validateChipTotal() {
        try {
            if (getTotalChips() != getConfig().getInitialTotalChips()) {
                throw new IllegalArgumentException(
                    "Stacks plus commitments must conserve match chips.");
            }
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException(
                "Chip totals exceed the supported long range.", exception);
        }
    }

    public GameConfig getConfig() { return hand.config(); }
    public String getHandId() { return hand.handId(); }
    public GamePhase getPhase() { return round.phase(); }
    public List<Player> getPlayers() {
        return players.stream().map(PlayerState::getPlayer)
                .collect(Collectors.toUnmodifiableList());
    }
    HandContext handContext() { return hand; }
    RoundState currentRound() { return round; }

    public List<PlayerState> getPlayerStates() { return players; }
    public HandPositions getPositions() { return hand.positions(); }
    public int getDealerSeat() { return getPositions().getDealerSeat(); }
    public int getSmallBlindSeat() { return getPositions().getSmallBlindSeat(); }
    public int getBigBlindSeat() { return getPositions().getBigBlindSeat(); }
    public Optional<String> getCurrentActorId() { return round.actor(); }
    public OptionalInt getCurrentActorSeat() {
        return currentActor().stream().mapToInt(actor -> actor.getPlayer().getSeat()).findFirst();
    }

    Optional<PlayerState> currentActor() {
        return round.actor().flatMap(this::findPlayer);
    }

    Optional<PlayerState> findPlayer(String playerId) {
        return players.stream().filter(state -> state.getPlayerId().equals(playerId))
                .findFirst();
    }

    public List<Card> getCommunityCards() { return board.communityCards(); }
    public List<Card> getRemainingDeck() { return board.remainingDeck(); }
    public BettingProgress getBettingProgress() { return round.betting(); }
    public long getCurrentBet() { return round.betting().getCurrentBet(); }
    public long getLastFullRaiseSize() { return round.betting().getLastFullRaiseSize(); }

    long minimumFullIncrease() {
        return getCurrentBet() == 0 ? getConfig().getBigBlind() : getLastFullRaiseSize();
    }

    /** @throws IllegalArgumentException for seats outside 0-5 */
    public long getCommittedChips(int seat) {
        if (seat < 0 || seat >= players.size()) {
            throw new IllegalArgumentException("Seat must be between zero and five.");
        }
        return players.get(seat).getHandContribution();
    }

    /** Derived from whole-hand contributions, which include the current round. */
    public long getPot() {
        long pot = 0;
        for (PlayerState state : players) {
            pot = Math.addExact(pot, state.getHandContribution());
        }
        return pot;
    }

    public long getTotalChips() {
        long total = getPot();
        for (PlayerState state : players) {
            total = Math.addExact(total, state.getPlayer().getChipStack());
        }
        return total;
    }

    /** @throws IllegalArgumentException if the viewer is not a player in this match */
    public GameView viewFor(String playerId) {
        return viewFor(playerId, true);
    }

    /** Captures a seat view with the owner's cards either revealed or concealed. */
    public GameView viewFor(String playerId, boolean revealOwnerCards) {
        PlayerState seat = findPlayer(playerId).orElseThrow(() ->
                new IllegalArgumentException("A view requires an existing player ID."));
        PlayerView owner = revealOwnerCards ? new PlayerView(seat, playerId) : new PlayerView(seat);
        return new GameView(this, owner);
    }
}
