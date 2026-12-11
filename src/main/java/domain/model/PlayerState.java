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
        if (roundContribution < 0 || handContribution < roundContribution
                || player.getChipStack() > Long.MAX_VALUE - handContribution) {
            throw new IllegalArgumentException("Invalid player, status or contribution.");
        }
    }

    private void validateHoleCards() {
        boolean incompleteHolding =
                !holeCards.isEmpty() && holeCards.size() != GameConfig.HOLE_CARDS_PER_PLAYER;
        if (incompleteHolding
                || new HashSet<>(holeCards).size() != holeCards.size()) {
            throw new IllegalArgumentException("Hole cards must be empty or two distinct cards.");
        }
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
        long posted = Math.min(player.getChipStack(), blind);
        long remaining = player.getChipStack() - posted;
        PlayerStatus status = remaining == 0 ? PlayerStatus.ALL_IN : PlayerStatus.ACTIVE;
        return new PlayerState(player.withChipStack(remaining), status, List.of(), posted, posted);
    }

    PlayerState afterAction(AcceptedAction action) {
        long added = action.getChipsAdded();
        long remainingStack = player.getChipStack() - added;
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
        long chips = Math.addExact(player.getChipStack(), credited);
        PlayerStatus settledStatus = chips == 0 ? PlayerStatus.ELIMINATED : PlayerStatus.ACTIVE;
        return new PlayerState(player.withChipStack(chips), settledStatus,
                chips == 0 ? List.of() : holeCards, 0, 0);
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
