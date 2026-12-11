package domain.model;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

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
        this.player = player;
        this.status = status;
        this.holeCards = List.copyOf(cards);
        this.roundContribution = round;
        this.handContribution = hand;
        validateContributions();
        validateHoleCards();
        validateStatus();
    }

    private void validateContributions() {
        if (!contributionsFit()) {
            throw new IllegalArgumentException("Invalid player, status or contribution.");
        }
    }

    private boolean contributionsFit() {
        if (roundContribution < 0 || handContribution < roundContribution) {
            return false;
        }
        long remainingStack = player.getChipStack();
        long largestSafeStack = Long.MAX_VALUE - handContribution;
        return remainingStack <= largestSafeStack;
    }

    private void validateHoleCards() {
        if (!hasValidHolding()) {
            throw new IllegalArgumentException("Hole cards must be empty or two distinct cards.");
        }
    }

    private boolean hasValidHolding() {
        int cardCount = holeCards.size();
        if (cardCount != 0 && cardCount != GameConfig.HOLE_CARDS_PER_PLAYER) {
            return false;
        }
        Set<Card> distinctCards = new HashSet<>(holeCards);
        return distinctCards.size() == cardCount;
    }

    private void validateStatus() {
        switch (status) {
            case ALL_IN:
                requireAllInStack();
                break;
            case ELIMINATED:
                requireEmptySeat();
                break;
            default:
                requireLiveStack();
                break;
        }
    }

    private void requireAllInStack() {
        if (player.getChipStack() != 0 || handContribution == 0) {
            throw new IllegalArgumentException(
                    "An all-in player has zero remaining chips and a commitment.");
        }
    }

    private void requireEmptySeat() {
        if (player.getChipStack() != 0 || handContribution != 0 || !holeCards.isEmpty()) {
            throw new IllegalArgumentException(
                    "An eliminated seat has no chips, commitments or cards.");
        }
    }

    private void requireLiveStack() {
        if (player.getChipStack() == 0) {
            throw new IllegalArgumentException("A zero-stack live player must be marked all-in.");
        }
    }

    PlayerState postingBlind(long blind) {
        long openingStack = player.getChipStack();
        long posted = Math.min(openingStack, blind);
        long remainingStack = openingStack - posted;
        PlayerStatus afterBlind = remainingStack == 0 ? PlayerStatus.ALL_IN : PlayerStatus.ACTIVE;
        Player updated = player.withChipStack(remainingStack);
        return new PlayerState(updated, afterBlind, List.of(), posted, posted);
    }

    PlayerState afterAction(AcceptedAction action) {
        long added = action.getChipsAdded();
        long previousStack = player.getChipStack();
        long remainingStack = previousStack - added;
        Player updated = player.withChipStack(remainingStack);
        PlayerStatus nextStatus = statusAfter(action);
        long roundAfter = action.getRoundContributionAfter();
        long committedAfter = handContribution + added;
        return new PlayerState(updated, nextStatus, holeCards, roundAfter, committedAfter);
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
        long unpaidStack = player.getChipStack();
        long settledStack = Math.addExact(unpaidStack, credited);
        boolean eliminated = settledStack == 0;
        PlayerStatus settledStatus = eliminated ? PlayerStatus.ELIMINATED : PlayerStatus.ACTIVE;
        Player updated = player.withChipStack(settledStack);
        List<Card> paidHolding = eliminated ? List.of() : holeCards;
        return new PlayerState(updated, settledStatus, paidHolding, 0, 0);
    }

    String getPlayerId() { return player.getId(); }

    public Player getPlayer() { return player; }
    public PlayerStatus getStatus() { return status; }
    public List<Card> getHoleCards() { return holeCards; }
    public long getRoundContribution() { return roundContribution; }
    public long getHandContribution() { return handContribution; }
    /** Whether this seat takes part in dealing and assigning hand positions. */
    public boolean isDealtSeat() {
        return status != PlayerStatus.ELIMINATED;
    }
    public boolean canAct() { return status == PlayerStatus.ACTIVE; }
    public boolean isParticipating() {
        return status == PlayerStatus.ACTIVE || status == PlayerStatus.ALL_IN;
    }
}
