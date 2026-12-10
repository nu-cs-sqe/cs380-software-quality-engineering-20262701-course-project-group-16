package domain.model;

import java.util.HashSet;
import java.util.List;

/** Immutable per-hand state; hand contribution includes the current round contribution. */
public final class PlayerState {
    private final Player player;
    private final PlayerStatus status;
    private final List<Card> holeCards;
    private final long roundContribution;
    private final long handContribution;

    /** @throws IllegalArgumentException for inconsistent status, cards or chip amounts */
    public PlayerState(Player player, PlayerStatus status, List<Card> cards,
            long round, long hand) {
        validateContributions(player.getChipStack(), round, hand);
        validateHoleCards(cards);
        validateStatus(player.getChipStack(), status, hand, cards);
        this.player = player;
        this.status = status;
        this.holeCards = List.copyOf(cards);
        this.roundContribution = round;
        this.handContribution = hand;
    }

    private static void validateContributions(long stack, long round, long hand) {
        if (round < 0 || hand < round || stack > Long.MAX_VALUE - hand) {
            throw new IllegalArgumentException("Invalid player, status or contribution.");
        }
    }

    private static void validateHoleCards(List<Card> cards) {
        boolean incompleteHolding =
                !cards.isEmpty() && cards.size() != GameConfig.HOLE_CARDS_PER_PLAYER;
        if (incompleteHolding
                || new HashSet<>(cards).size() != cards.size()) {
            throw new IllegalArgumentException("Hole cards must be empty or two distinct cards.");
        }
    }

    private static void validateStatus(long chips, PlayerStatus status, long hand,
            List<Card> cards) {
        if ((status == PlayerStatus.ACTIVE || status == PlayerStatus.FOLDED) && chips == 0) {
            throw new IllegalArgumentException("A zero-stack live player must be marked all-in.");
        }
        if (status == PlayerStatus.ALL_IN && (chips != 0 || hand == 0)) {
            throw new IllegalArgumentException(
                "An all-in player has zero remaining chips and a commitment.");
        }
        if (status == PlayerStatus.DEPARTED && (hand != 0 || !cards.isEmpty())) {
            throw new IllegalArgumentException("A departed seat has no new commitments or cards.");
        }
        if (status == PlayerStatus.ELIMINATED && (chips != 0 || hand != 0 || !cards.isEmpty())) {
            throw new IllegalArgumentException(
                "An eliminated seat has no chips, commitments or cards.");
        }
    }

    static PlayerState postingBlind(Player player, long blind) {
        long posted = Math.min(player.getChipStack(), blind);
        long remaining = player.getChipStack() - posted;
        PlayerStatus status = remaining == 0 ? PlayerStatus.ALL_IN : PlayerStatus.ACTIVE;
        return new PlayerState(player.withChipStack(remaining), status, List.of(), posted, posted);
    }

    PlayerState afterAction(AcceptedAction action) {
        long added = action.getChipsAdded();
        Player updated = player.withChipStack(player.getChipStack() - added);
        return new PlayerState(updated, statusAfter(action), holeCards,
                action.getRoundContributionAfter(), handContribution + added);
    }

    private PlayerStatus statusAfter(AcceptedAction action) {
        if (action.getType() == ResolvedActionType.FOLD) {
            return PlayerStatus.FOLDED;
        }
        return action.becameAllIn() ? PlayerStatus.ALL_IN : status;
    }

    PlayerState forNextStreet() {
        return new PlayerState(player, status, holeCards, 0, handContribution);
    }

    PlayerState afterSettlement(long credited) {
        long chips = Math.addExact(player.getChipStack(), credited);
        return new PlayerState(player.withChipStack(chips), statusAfterSettlement(chips),
                chips == 0 ? List.of() : holeCards, 0, 0);
    }

    private PlayerStatus statusAfterSettlement(long chips) {
        if (status == PlayerStatus.DEPARTED) {
            return PlayerStatus.DEPARTED;
        }
        return chips == 0 ? PlayerStatus.ELIMINATED : PlayerStatus.ACTIVE;
    }

    public Player getPlayer() { return player; }
    public PlayerStatus getStatus() { return status; }
    public List<Card> getHoleCards() { return holeCards; }
    public long getRoundContribution() { return roundContribution; }
    public long getHandContribution() { return handContribution; }
    /** Whether this seat takes part in dealing and assigning hand positions. */
    public boolean isDealtSeat() {
        return status != PlayerStatus.ELIMINATED && status != PlayerStatus.DEPARTED;
    }
    public boolean canAct() { return status == PlayerStatus.ACTIVE; }
    public boolean isParticipating() {
        return status == PlayerStatus.ACTIVE || status == PlayerStatus.ALL_IN;
    }
}
