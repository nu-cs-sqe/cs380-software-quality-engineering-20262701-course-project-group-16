package domain.model;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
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
        List<Card> communityCards = board.communityCards();
        BoardState dealtBoard = new BoardState(communityCards, remainingDeck);
        Optional<String> actor = round.actor();
        BettingProgress betting = round.betting();
        RoundState preflop = new RoundState(GamePhase.PREFLOP, actor, betting);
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
        long initialChips = config.getInitialTotalChips();
        long bigBlind = config.getBigBlind();
        long chipsAboveBigBlind = initialChips - bigBlind;
        long maximumRaises = Math.max(0, chipsAboveBigBlind);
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
        Optional<PlayerState> seat = findPlayer(playerId);
        PlayerState aggressor = seat.orElseThrow(() ->
                new IllegalArgumentException("Unknown preflop aggressor."));
        if (getPhase() != GamePhase.COMPLETION && !aggressor.isDealtSeat()) {
            throw new IllegalArgumentException(
                    "An undealt seat did not participate in this hand.");
        }
        return aggressor;
    }

    private void validateContinuationBet(PlayerState aggressor) {
        OptionalLong continuationBet = history.getFlopCBetAmount();
        if (continuationBet.isEmpty()) {
            return;
        }
        long amount = continuationBet.orElseThrow();
        if (!continuationBetFitsHand(aggressor, amount)) {
            throw new IllegalArgumentException(
                    "The recorded flop c-bet is inconsistent with this hand.");
        }
    }

    private boolean continuationBetFitsHand(PlayerState aggressor, long amount) {
        GamePhase phase = getPhase();
        if (phase == GamePhase.FLOP) {
            long flopContribution = aggressor.getRoundContribution();
            if (flopContribution < amount) {
                return false;
            }
        }
        if (phase == GamePhase.COMPLETION) {
            return true; // Payout clears commitments but leaves their history in place.
        }

        long handContribution = aggressor.getHandContribution();
        if (handContribution < amount) {
            return false;
        }
        return phase != GamePhase.PREFLOP;
    }

    private void validatePositions(SeatOrder seats) {
        if (getPhase() == GamePhase.COMPLETION) {
            return; // Last hand's positions remain historical after elimination and payout.
        }
        HandPositions expected = expectedPositions(seats);
        HandPositions actual = getPositions();
        if (!blindSeatsMatch(actual, expected)) {
            throw new IllegalArgumentException(
                "Positions must follow clockwise and heads-up rules.");
        }
    }

    private boolean blindSeatsMatch(HandPositions actual, HandPositions expected) {
        if (actual.getSmallBlindSeat() != expected.getSmallBlindSeat()) {
            return false;
        }
        return actual.getBigBlindSeat() == expected.getBigBlindSeat();
    }

    private HandPositions expectedPositions(SeatOrder seats) {
        try {
            return seats.positionsFor(getDealerSeat());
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
        List<Card> holes = collectHoleCards();
        Set<Card> distinctHoleCards = new HashSet<>(holes);
        boolean repeatedInHands = distinctHoleCards.size() != holes.size();
        if (repeatedInHands || sharesCardsWithBoardOrDeck(holes)) {
            throw new IllegalArgumentException("A physical card cannot occur in two locations.");
        }
    }

    private List<Card> collectHoleCards() {
        List<Card> holes = new ArrayList<>();
        for (PlayerState player : players) {
            holes.addAll(player.getHoleCards());
        }
        return holes;
    }

    private boolean sharesCardsWithBoardOrDeck(List<Card> holes) {
        for (Card card : holes) {
            if (board.contains(card)) {
                return true;
            }
        }
        return false;
    }

    private void requireBoardSizeForPhase() {
        GamePhase phase = getPhase();
        List<Card> community = board.communityCards();
        if (!phase.acceptsBoardSize(community.size())) {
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
        GamePhase phase = getPhase();
        if (phase == GamePhase.SETUP) {
            return !cards.isEmpty();
        }
        if (phase == GamePhase.COMPLETION || !player.isDealtSeat()) {
            return false;
        }
        return cards.size() != GameConfig.HOLE_CARDS_PER_PLAYER;
    }

    private void validateBetting() {
        validateBettingAmounts();
        validateDecisionPlayers();
        requireAwardedPotAtCompletion();
    }

    private void validateBettingAmounts() {
        long target = BettingProgress.wagerToMatch(players);
        boolean validTarget = getCurrentBet() == target || hasShortBlindTarget(target);
        long lastFullRaise = getLastFullRaiseSize();
        GameConfig config = getConfig();
        boolean validRaise = lastFullRaise >= config.getBigBlind();
        if (!validTarget || !validRaise) {
            throw new IllegalArgumentException("Current bet or last full raise is inconsistent.");
        }
    }

    private void validateDecisionPlayers() {
        Set<String> active = players.stream().filter(PlayerState::canAct)
                .map(PlayerState::getPlayerId).collect(Collectors.toSet());
        BettingProgress betting = round.betting();
        if (!betting.onlyActivePlayersHaveDecisions(active)) {
            throw new IllegalArgumentException(
                    "Only active players may have pending decisions or raise rights.");
        }
    }

    private void requireAwardedPotAtCompletion() {
        if (getPhase() != GamePhase.COMPLETION) {
            return;
        }
        long unawardedChips = getPot();
        if (unawardedChips != 0) {
            throw new IllegalArgumentException(
                "Completed hands must have awarded all committed chips.");
        }
    }

    private boolean hasShortBlindTarget(long highestContribution) {
        GamePhase phase = getPhase();
        if (phase != GamePhase.SETUP && phase != GamePhase.PREFLOP) {
            return false;
        }
        if (history.getFinalPreflopAggressorId().isPresent()) {
            return false;
        }
        int bigBlindSeat = getBigBlindSeat();
        PlayerState bigBlind = players.get(bigBlindSeat);
        if (bigBlind.getStatus() != PlayerStatus.ALL_IN) {
            return false;
        }

        GameConfig config = getConfig();
        long nominalBigBlind = config.getBigBlind();
        if (highestContribution >= nominalBigBlind) {
            return false;
        }
        return getCurrentBet() == nominalBigBlind;
    }

    private void validateChipTotal() {
        try {
            long currentChips = getTotalChips();
            long initialChips = getConfig().getInitialTotalChips();
            if (currentChips != initialChips) {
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
        Optional<PlayerState> actor = currentActor();
        if (actor.isEmpty()) {
            return OptionalInt.empty();
        }
        PlayerState actingSeat = actor.orElseThrow();
        Player player = actingSeat.getPlayer();
        int seat = player.getSeat();
        return OptionalInt.of(seat);
    }

    Optional<PlayerState> currentActor() {
        return round.actor().flatMap(this::findPlayer);
    }

    Optional<PlayerState> findPlayer(String playerId) {
        for (PlayerState player : players) {
            if (player.getPlayerId().equals(playerId)) {
                return Optional.of(player);
            }
        }
        return Optional.empty();
    }

    public List<Card> getCommunityCards() { return board.communityCards(); }
    public List<Card> getRemainingDeck() { return board.remainingDeck(); }
    public BettingProgress getBettingProgress() { return round.betting(); }
    public long getCurrentBet() { return round.betting().getCurrentBet(); }
    public long getLastFullRaiseSize() { return round.betting().getLastFullRaiseSize(); }

    long minimumFullIncrease() {
        if (getCurrentBet() == 0) {
            GameConfig config = getConfig();
            return config.getBigBlind();
        }
        return getLastFullRaiseSize();
    }

    /** @throws IllegalArgumentException for seats outside 0-5 */
    public long getCommittedChips(int seat) {
        if (seat < 0 || seat >= players.size()) {
            throw new IllegalArgumentException("Seat must be between zero and five.");
        }
        PlayerState player = players.get(seat);
        return player.getHandContribution();
    }

    /** Derived from whole-hand contributions, which include the current round. */
    public long getPot() {
        long pot = 0;
        for (PlayerState state : players) {
            long contribution = state.getHandContribution();
            pot = Math.addExact(pot, contribution);
        }
        return pot;
    }

    public long getTotalChips() {
        long total = getPot();
        for (PlayerState state : players) {
            Player player = state.getPlayer();
            long remainingStack = player.getChipStack();
            total = Math.addExact(total, remainingStack);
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
