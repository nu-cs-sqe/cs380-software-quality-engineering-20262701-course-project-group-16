package application;

import application.ReviewedHand.*;
import domain.model.*;
import java.util.*;

/** Coordinates mandatory showdown decisions and voluntary disclosure of private cards. */
class ShowdownChoices {
    private final ReviewCards cards;
    private final Set<Rule> rules;
    private final Set<String> folded = new HashSet<>();
    private final Set<String> deferred = new LinkedHashSet<>();
    private final ShowdownClaims claims;
    private boolean finishedBetting;

    ShowdownChoices(ReviewCards cards, Set<Rule> rules) {
        this.cards = cards;
        this.rules = Set.copyOf(rules);
        this.claims = new ShowdownClaims(cards, this.rules);
    }

    void recordFold(AcceptedAction action, boolean showFold) {
        String id = action.getPlayerId();
        if (action.getType() != ResolvedActionType.FOLD) {
            return;
        }
        folded.add(id);
        if (showFold || shouldShowBotFold(id)) {
            showOptionally(id);
        }
    }

    private boolean shouldShowBotFold(String id) {
        return rules.contains(Rule.SHOW_BOTS) && cards.isBot(id);
    }

    void recordRiverAggressor(AcceptedAction action) {
        claims.recordRiverAggressor(action);
    }

    void finishBetting() {
        finishedBetting = true;
        finishChoices();
    }

    void startRiverDisclosure(GameState state, List<PlayerState> live) {
        claims.startRiverDisclosure(state, live);
    }

    Optional<String> nextToShow() { return claims.nextToShow(); }

    Set<String> folded() { return Set.copyOf(folded); }
    boolean immediate() { return rules.contains(Rule.IMMEDIATE_FOLD_SHOW); }
    void showCards(String id) {
        if (requiresShowdownChoice(id)) {
            claims.tableNext();
            finishChoices();
        } else {
            showOptionally(id);
        }
    }

    void muckCards(String id) {
        if (requiresShowdownChoice(id)) {
            claims.muckNext();
            finishChoices();
        } else {
            muckOptionally(id);
        }
    }

    private boolean requiresShowdownChoice(String id) {
        cards.requireDealtHuman(id);
        if (!mayChangeDisclosure(id)) {
            throw new IllegalArgumentException("This seat cannot make a disclosure decision.");
        }
        Disclosure timing = disclosureTiming(id).orElseThrow(() ->
                new IllegalArgumentException("Wait for this seat's showdown turn."));
        return timing == Disclosure.REQUIRED;
    }

    Optional<Disclosure> disclosure(String id) {
        if (!mayChangeDisclosure(id)) {
            return Optional.empty();
        }
        return disclosureTiming(id);
    }

    private boolean mayChangeDisclosure(String id) {
        boolean claimWithdrawn = claims.hasWithdrawn(id);
        return cards.mayChangeDisclosure(id, claimWithdrawn);
    }

    private Optional<Disclosure> disclosureTiming(String id) {
        Optional<String> nextClaimant = nextToShow();
        if (nextClaimant.filter(id::equals).isPresent()) {
            return Optional.of(Disclosure.REQUIRED);
        }
        if (showdownChoicesComplete()) {
            return Optional.of(Disclosure.OPTIONAL);
        }
        if (folded.contains(id)) {
            Disclosure timing = immediate() ? Disclosure.OPTIONAL : Disclosure.DEFERRED;
            return Optional.of(timing);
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
        if (!finishedBetting) {
            return false;
        }
        return nextToShow().isEmpty();
    }

    private void finishChoices() {
        claims.advanceToHumanDecision();
        if (nextToShow().isEmpty()) {
            publishOptionalShows();
        }
    }

    private void publishOptionalShows() {
        deferred.forEach(cards::showVoluntarily);
        deferred.clear();
        if (rules.contains(Rule.SHOW_BOTS)) {
            cards.exposeHiddenBots();
        }
    }

    Set<String> withdrawnClaims() { return claims.withdrawnClaims(); }

    boolean showAfterHand(String id) {
        cards.requireDealtHuman(id);
        return deferred.contains(id);
    }
}
