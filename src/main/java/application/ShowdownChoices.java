package application;

import application.ReviewedHand.Disclosure;
import application.ReviewedHand.Rule;
import domain.model.*;
import java.util.*;

/** Orders showdown claims and publishes deferred choices once all claimants have acted. */
class ShowdownChoices {
    private final ReviewCards cards;
    private final Set<Rule> rules;
    private final Set<String> folded = new HashSet<>();
    private final Set<String> forfeited = new HashSet<>();
    private final Set<String> deferred = new LinkedHashSet<>();
    private final Deque<String> pending = new ArrayDeque<>();
    private Optional<String> riverAggressor = Optional.empty();
    private boolean finishedBetting;

    ShowdownChoices(ReviewCards cards, Set<Rule> rules) {
        this.cards = cards;
        this.rules = Set.copyOf(rules);
    }

    void recordFold(AcceptedAction action, boolean showFold) {
        String id = action.getPlayerId();
        if (action.getType() != ResolvedActionType.FOLD) {
            return;
        }
        folded.add(id);
        if (showFold || (rules.contains(Rule.SHOW_BOTS) && cards.isBot(id))) {
            showOptionally(id);
        }
    }

    void recordRiverAggressor(AcceptedAction action) {
        if (action.isRiverWager()) {
            riverAggressor = Optional.of(action.getPlayerId());
        }
    }

    void finishBetting() {
        finishedBetting = true;
        finishChoices();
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

    Set<String> folded() { return Set.copyOf(folded); }
    boolean immediate() { return rules.contains(Rule.IMMEDIATE_FOLD_SHOW); }
    void showCards(String id) {
        if (requiresShowdownChoice(id)) {
            String claimant = pending.removeFirst();
            cards.table(claimant);
            finishChoices();
        } else {
            showOptionally(id);
        }
    }

    void muckCards(String id) {
        if (requiresShowdownChoice(id)) {
            String claimant = pending.removeFirst();
            withdrawClaim(claimant);
            finishChoices();
        } else {
            muckOptionally(id);
        }
    }

    private boolean requiresShowdownChoice(String id) {
        cards.requireDealtHuman(id);
        if (!cards.mayChangeDisclosure(id, forfeited)) {
            throw new IllegalArgumentException("This seat cannot make a disclosure decision.");
        }
        return disclosureTiming(id).orElseThrow(() ->
                new IllegalArgumentException("Wait for this seat's showdown turn."))
                == Disclosure.REQUIRED;
    }

    Optional<Disclosure> disclosure(String id) {
        return cards.mayChangeDisclosure(id, forfeited) ? disclosureTiming(id) : Optional.empty();
    }

    private Optional<Disclosure> disclosureTiming(String id) {
        if (nextToShow().filter(id::equals).isPresent()) {
            return Optional.of(Disclosure.REQUIRED);
        }
        if (showdownChoicesComplete()) {
            return Optional.of(Disclosure.OPTIONAL);
        }
        if (folded.contains(id)) {
            return Optional.of(immediate() ? Disclosure.OPTIONAL : Disclosure.DEFERRED);
        }
        return Optional.empty();
    }

    private void showOptionally(String id) {
        if (immediate() || showdownChoicesComplete()) {
            cards.showVoluntarily(id);
        } else {
            deferred.add(id);
        }
    }

    private void muckOptionally(String id) {
        deferred.remove(id);
        cards.muck(id);
    }

    private boolean showdownChoicesComplete() {
        return finishedBetting && pending.isEmpty();
    }

    private void finishChoices() {
        resolveBotChoices();
        if (pending.isEmpty()) {
            publishOptionalShows();
        }
    }

    private void resolveBotChoices() {
        while (!pending.isEmpty()) {
            String id = pending.getFirst();
            if (pending.size() == 1 && !cards.anyTabled()) {
                // The sole claimant keeps the pot and can still choose to show later.
                pending.removeFirst();
                return;
            }
            if (!cards.isBot(id)) {
                return;
            }
            resolveBotChoice(pending.removeFirst());
        }
    }

    private void publishOptionalShows() {
        deferred.forEach(cards::showVoluntarily);
        deferred.clear();
        if (rules.contains(Rule.SHOW_BOTS)) {
            cards.exposeHiddenBots();
        }
    }

    private void resolveBotChoice(String id) {
        if (rules.contains(Rule.SHOW_BOTS) || cards.canBeatTabled(id)) {
            cards.table(id);
        } else {
            withdrawClaim(id);
        }
    }

    private void withdrawClaim(String id) {
        forfeited.add(id);
        cards.muck(id);
    }

    Set<String> withdrawnClaims() {
        if (!pending.isEmpty()) {
            throw new IllegalStateException("Finish the showdown decisions before paying the pot.");
        }
        return Set.copyOf(forfeited);
    }

    boolean showAfterHand(String id) {
        cards.requireDealtHuman(id);
        return deferred.contains(id);
    }
}
