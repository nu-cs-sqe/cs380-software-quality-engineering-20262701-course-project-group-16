package application;

import domain.model.*;
import java.util.*;
import java.util.stream.Collectors;

/** Owns disclosure and the public journal for one deal. The undealt deck never enters the log. */
public final class ReviewedHand {
    public enum Visibility { HIDDEN, VOLUNTARILY_SHOWN, SHOWDOWN_REVEALED, MUCKED }
    public enum Disclosure { REQUIRED, OPTIONAL, DEFERRED }
    public enum Rule {
        IMMEDIATE_FOLD_SHOW, SHOW_BOTS, TABLE_LIVE_HANDS;

        public static Set<Rule> forTable(boolean immediate, boolean showBots,
                boolean tableLiveHands) {
            Set<Rule> rules = EnumSet.noneOf(Rule.class);
            if (immediate) {
                rules.add(Rule.IMMEDIATE_FOLD_SHOW);
            }
            if (showBots) {
                rules.add(Rule.SHOW_BOTS);
            }
            if (tableLiveHands) {
                rules.add(Rule.TABLE_LIVE_HANDS);
            }
            return Set.copyOf(rules);
        }
    }

    private final ReviewCards cards;
    private final HandHistory history;
    private final ShowdownChoices choices;

    ReviewedHand(GameState opening, Map<String, Long> openingStacks, Set<Rule> rules) {
        history = new HandHistory(opening, openingStacks);
        cards = new ReviewCards(opening.getPlayerStates(), history);
        choices = new ShowdownChoices(cards, rules);
        advance(opening, opening.getPhase() == GamePhase.SHOWDOWN);
    }

    void accepted(AcceptedAction action, boolean showFold) {
        history.action(action);
        choices.recordFold(action, showFold);
        choices.recordRiverAggressor(action);
    }

    void advance(GameState next, boolean terminal) {
        List<PlayerState> live = next.getPlayerStates().stream()
                .filter(PlayerState::isParticipating).collect(Collectors.toUnmodifiableList());
        boolean revealAllIn = terminal && isContestedAllIn(live);
        if (revealAllIn) {
            cards.exposeForRunout(live, next.getCommunityCards().size());
        }
        cards.deal(next.getCommunityCards());
        if (terminal) {
            startShowdown(next, live, revealAllIn);
        }
    }

    private boolean isContestedAllIn(List<PlayerState> live) {
        return live.size() > 1 && live.stream()
                .anyMatch(seat -> seat.getStatus() == PlayerStatus.ALL_IN);
    }

    private void startShowdown(GameState state, List<PlayerState> live, boolean exposedAllIn) {
        history.showdown();
        if (!exposedAllIn && live.size() > 1) {
            choices.startRiverDisclosure(state, live);
        }
        choices.finishBetting();
    }

    public Optional<String> nextToShow() { return choices.nextToShow(); }
    public Map<String, Visibility> visibility() { return cards.visibility(); }
    public Map<String, List<Card>> shown() { return cards.shown(); }
    public List<Map<String, Object>> events() { return history.events(); }
    public Set<String> folded() { return choices.folded(); }
    public boolean immediate() { return choices.immediate(); }
    public Map<String, Object> runout() { return cards.runout(); }

    /** The desktop adapter authorizes the active seat owner before this private read. */
    public List<Card> ownerCards(String id) { return cards.ownerCards(id); }

    void showCards(String id) { choices.showCards(id); }
    void muckCards(String id) { choices.muckCards(id); }
    Set<String> withdrawnClaims() { return choices.withdrawnClaims(); }
    public Optional<Disclosure> disclosure(String id) { return choices.disclosure(id); }
    public boolean showAfterHand(String id) { return choices.showAfterHand(id); }

    void paid(Settlement settlement) {
        cards.recordWinners(settlement.getPayouts());
        history.award(settlement, categories());
    }

    public Map<String, List<Card>> winningCards() { return cards.winningCards(); }

    public Map<String, String> categories() { return cards.categories(); }
}
