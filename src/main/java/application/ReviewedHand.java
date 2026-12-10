package application;

import domain.model.AcceptedAction;
import domain.model.BettingStreet;
import domain.model.Card;
import domain.model.GameConfig;
import domain.model.GamePhase;
import domain.model.GameState;
import domain.model.PlayerState;
import domain.model.PlayerStatus;
import domain.model.ResolvedActionType;
import domain.model.Settlement;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** Owns disclosure and the public journal for one deal. The undealt deck never enters the log. */
public final class ReviewedHand {
    public enum Visibility { HIDDEN, VOLUNTARILY_SHOWN, SHOWDOWN_REVEALED, MUCKED }
    public enum Disclosure { REQUIRED, OPTIONAL, DEFERRED }
    private final ReviewCards cards;
    private final Set<String> folded = new HashSet<>();
    private final Set<String> forfeited = new HashSet<>();
    private final Set<String> deferred = new LinkedHashSet<>();
    private final Deque<String> pending = new ArrayDeque<>();
    private final HandHistory history;
    private final boolean immediate;
    private final boolean showBots;
    private final boolean tableLiveHands;
    private Optional<String> riverAggressor = Optional.empty();
    private boolean finishedBetting;

    ReviewedHand(GameState opening, boolean immediate, boolean showBots) {
        this(opening, immediate, showBots, false);
    }

    ReviewedHand(GameState opening, boolean immediate, boolean showBots, boolean tableLiveHands) {
        this.tableLiveHands = tableLiveHands;
        this.immediate = immediate;
        this.showBots = showBots;
        history = new HandHistory(opening);
        cards = new ReviewCards(opening.getPlayerStates(), history);
        advance(opening, opening.getPhase() == GamePhase.SHOWDOWN);
    }

    void accepted(AcceptedAction action, GameState next, boolean terminal, boolean showFold) {
        history.action(action);
        recordFold(action, showFold);
        recordRiverAggressor(action);
        advance(next, terminal);
    }

    private void recordFold(AcceptedAction action, boolean showFold) {
        String id = action.getPlayerId();
        if (action.getType() == ResolvedActionType.FOLD) {
            folded.add(id);
            if (showFold || (cards.isBot(id) && showBots)) {
                showOptionally(id);
            }
        }
    }

    private void recordRiverAggressor(AcceptedAction action) {
        if (action.getStreet() == BettingStreet.RIVER && (action.getType() == ResolvedActionType.BET
                || action.getType() == ResolvedActionType.RAISE)) {
            riverAggressor = Optional.of(action.getPlayerId());
        }
    }

    private void advance(GameState next, boolean terminal) {
        List<PlayerState> live = next.getPlayerStates().stream()
                .filter(PlayerState::isParticipating).collect(Collectors.toList());
        boolean revealAllIn = terminal && isContestedAllIn(live);
        if (revealAllIn) {
            cards.exposeForRunout(live, next.getCommunityCards().size());
        }
        cards.deal(next.getCommunityCards());
        if (terminal) {
            startShowdown(next, live, revealAllIn);
        }
    }

    private static boolean isContestedAllIn(List<PlayerState> live) {
        return live.size() > 1 && live.stream()
                .anyMatch(seat -> seat.getStatus() == PlayerStatus.ALL_IN);
    }

    private void startShowdown(GameState state, List<PlayerState> live, boolean exposedAllIn) {
        finishedBetting = true;
        history.showdown();
        if (!exposedAllIn && live.size() > 1) {
            startRiverDisclosure(state, live);
        }
        finishChoices();
    }

    private void startRiverDisclosure(GameState state, List<PlayerState> live) {
        int first = riverAggressor.flatMap(id -> live.stream()
                .filter(seat -> id.equals(seat.getPlayer().getId())).findFirst())
                .map(seat -> seat.getPlayer().getSeat()).orElse(state.getDealerSeat() + 1);
        live.sort(Comparator.comparingInt(seat ->
                Math.floorMod(seat.getPlayer().getSeat() - first, GameConfig.SEAT_COUNT)));
        for (PlayerState seat : live) {
            String id = seat.getPlayer().getId();
            if (tableLiveHands) {
                cards.table(id);
            } else {
                pending.addLast(id);
            }
        }
    }

    public Optional<String> nextToShow() {
        return pending.isEmpty() ? Optional.empty() : Optional.of(pending.getFirst());
    }

    public Map<String, Visibility> visibility() { return cards.visibility(); }
    public Map<String, List<Card>> shown() { return cards.shown(); }
    public List<Map<String, Object>> events() { return history.events(); }
    public Set<String> folded() { return Set.copyOf(folded); }
    public boolean immediate() { return immediate; }
    public Map<String, Object> runout() { return cards.runout(); }

    /** The desktop adapter authorizes the active seat owner before this private read. */
    public List<Card> ownerCards(String id) { return cards.ownerCards(id); }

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

    public Optional<Disclosure> disclosure(String id) {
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
            return Optional.of(immediate ? Disclosure.OPTIONAL : Disclosure.DEFERRED);
        }
        return Optional.empty();
    }

    private void showOptionally(String id) {
        if (immediate || showdownChoicesComplete()) {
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
        if (showBots) {
            cards.exposeHiddenBots();
        }
    }

    private void resolveBotChoice(String id) {
        if (showBots || cards.canBeatTabled(id)) {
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

    void paid(Settlement settlement) {
        cards.recordWinners(settlement.getPayouts());
        history.award(settlement, categories());
    }

    public Map<String, List<Card>> winningCards() { return cards.winningCards(); }

    public boolean showAfterHand(String id) {
        cards.requireDealtHuman(id);
        return deferred.contains(id);
    }

    public Map<String, String> categories() { return cards.categories(); }
}
