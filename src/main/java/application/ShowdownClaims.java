package application;

import application.ReviewedHand.Rule;
import domain.model.*;
import java.util.*;

/** Orders live claimants, resolves bot decisions and records claims surrendered before payment. */
final class ShowdownClaims {
    private final ReviewCards cards;
    private final Set<Rule> rules;
    private final Set<String> forfeited = new HashSet<>();
    private final Deque<String> pending = new ArrayDeque<>();
    private Optional<String> riverAggressor = Optional.empty();

    ShowdownClaims(ReviewCards cards, Set<Rule> rules) {
        this.cards = cards;
        this.rules = rules;
    }

    void recordRiverAggressor(AcceptedAction action) {
        if (action.isRiverWager()) {
            riverAggressor = Optional.of(action.getPlayerId());
        }
    }

    void startRiverDisclosure(GameState state, List<PlayerState> live) {
        List<PlayerState> ordered = clockwiseClaimants(state, live);
        if (rules.contains(Rule.TABLE_LIVE_HANDS)) {
            for (PlayerState seat : ordered) {
                Player claimant = seat.getPlayer();
                cards.table(claimant.getId());
            }
            return;
        }
        for (PlayerState seat : ordered) {
            Player claimant = seat.getPlayer();
            pending.addLast(claimant.getId());
        }
    }

    private List<PlayerState> clockwiseClaimants(GameState state, List<PlayerState> live) {
        int first = firstDisclosureSeat(state, live);
        List<PlayerState> ordered = new ArrayList<>(live);
        ordered.sort(Comparator.comparingInt(claimant -> clockwiseDistance(claimant, first)));
        return ordered;
    }

    private int clockwiseDistance(PlayerState claimant, int firstSeat) {
        Player player = claimant.getPlayer();
        int offsetFromFirstSeat = player.getSeat() - firstSeat;
        return Math.floorMod(offsetFromFirstSeat, GameConfig.SEAT_COUNT);
    }

    private int firstDisclosureSeat(GameState state, List<PlayerState> live) {
        for (PlayerState seat : live) {
            Player claimant = seat.getPlayer();
            String playerId = claimant.getId();
            if (riverAggressor.filter(playerId::equals).isPresent()) {
                return claimant.getSeat();
            }
        }
        return state.getDealerSeat() + 1;
    }

    Optional<String> nextToShow() {
        return Optional.ofNullable(pending.peekFirst());
    }

    void tableNext() {
        String claimant = pending.getFirst();
        cards.table(claimant);
        pending.removeFirst();
    }

    void muckNext() {
        String claimant = pending.getFirst();
        withdrawClaim(claimant);
        pending.removeFirst();
    }

    void advanceToHumanDecision() {
        while (!pending.isEmpty()) {
            if (pending.size() == 1 && !cards.anyTabled()) {
                // The sole claimant keeps the pot and can still choose to show later.
                pending.removeFirst();
                return;
            }
            String id = pending.getFirst();
            if (!cards.isBot(id)) {
                return;
            }
            publishBotDecision(id);
            pending.removeFirst();
        }
    }

    private void publishBotDecision(String id) {
        if (rules.contains(Rule.SHOW_BOTS) || cards.canBeatTabled(id)) {
            cards.table(id);
        } else {
            withdrawClaim(id);
        }
    }

    private void withdrawClaim(String id) {
        cards.muck(id);
        forfeited.add(id);
    }

    boolean hasWithdrawn(String id) { return forfeited.contains(id); }

    Set<String> withdrawnClaims() {
        if (!pending.isEmpty()) {
            throw new IllegalStateException("Finish the showdown decisions before paying the pot.");
        }
        return Set.copyOf(forfeited);
    }
}
