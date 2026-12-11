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
        int first = firstDisclosureSeat(state, live);
        live.sort(Comparator.comparingInt(seat ->
                Math.floorMod(seat.getPlayer().getSeat() - first, GameConfig.SEAT_COUNT)));
        if (rules.contains(Rule.TABLE_LIVE_HANDS)) {
            live.forEach(seat -> cards.table(seat.getPlayer().getId()));
        } else {
            live.forEach(seat -> pending.addLast(seat.getPlayer().getId()));
        }
    }

    private int firstDisclosureSeat(GameState state, List<PlayerState> live) {
        for (PlayerState seat : live) {
            if (riverAggressor.filter(seat.getPlayer().getId()::equals).isPresent()) {
                return seat.getPlayer().getSeat();
            }
        }
        return state.getDealerSeat() + 1;
    }

    Optional<String> nextToShow() {
        return Optional.ofNullable(pending.peekFirst());
    }

    void tableNext() {
        cards.table(pending.removeFirst());
    }

    void muckNext() {
        forfeit(pending.removeFirst());
    }

    private void forfeit(String id) {
        forfeited.add(id);
        cards.muck(id);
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
            resolveBotClaim(pending.removeFirst());
        }
    }

    private void resolveBotClaim(String id) {
        if (rules.contains(Rule.SHOW_BOTS) || cards.canBeatTabled(id)) {
            cards.table(id);
        } else {
            forfeit(id);
        }
    }

    boolean hasWithdrawn(String id) { return forfeited.contains(id); }

    Set<String> withdrawnClaims() {
        if (!pending.isEmpty()) {
            throw new IllegalStateException("Finish the showdown decisions before paying the pot.");
        }
        return Set.copyOf(forfeited);
    }
}
