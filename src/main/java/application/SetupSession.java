package application;

import domain.model.GameState;
import domain.model.GameSetup;
import java.util.TreeMap;
import bot.EquityRequest;
import bot.learning.OpponentBeliefs;
import domain.model.GamePhase;
import domain.model.LegalActions;
import domain.model.Player;
import domain.model.PlayerState;
import domain.model.PlayerType;
import domain.model.AcceptedAction;
import domain.model.ActionRequest;
import domain.model.ActionType;
import domain.model.BettingEngine;
import domain.model.BettingResult;
import domain.model.ShowdownResolver;
import domain.model.ShowdownResult;
import domain.model.Settlement;
import domain.model.PotSettlement;
import java.util.List;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.Set;
import java.util.Map;
import java.util.Random;

/** Owns one played hand and explicit private-card handoffs. Use on the UI thread. */
public final class SetupSession implements BotSession {
    private final GameInitializer initializer;
    private final BettingEngine engine;
    private final ShowdownResolver resolver;
    private final Function<GameState, Consumer<AcceptedAction>> statisticsFactory;
    private Optional<Consumer<AcceptedAction>> statistics = Optional.empty();
    private final List<AcceptedAction> acceptedActions = new ArrayList<>();
    private Optional<GameState> state = Optional.empty();
    private Optional<ShowdownResult> result = Optional.empty();
    private Optional<Settlement> settlement = Optional.empty();
    private boolean savingSettlement;
    private Optional<MatchStatistics> totals = Optional.empty();
    private Optional<ProfileMatch> profileMatch = Optional.empty();
    private final PotSettlement payoutService = new PotSettlement();
    private final NextHand continuation;
    private Optional<PreparedSettlement> pendingSettlement = Optional.empty();
    private final Set<String> departed = new HashSet<>();
    private Optional<BotTable> bots = Optional.empty();
    private Optional<AccountTable> accountTable = Optional.empty();
    private boolean tableStopped;
    private long revision;
    private int viewerSeat;
    private boolean cardsRevealed;
    private Optional<ReviewedHand> review = Optional.empty();

    /** Enables ordered disclosure for this newly dealt hand in River Room. */
    public ReviewedHand beginReview(boolean immediate, boolean showBots) {
        return beginReview(immediate, showBots, false);
    }

    public ReviewedHand beginReview(boolean immediate, boolean showBots, boolean tableLiveHands) {
        if (review.isPresent() || !acceptedActions.isEmpty() || settlement.isPresent()) {
            throw new IllegalStateException("Start the review with the deal.");
        }
        ReviewedHand hand = new ReviewedHand(requireMatch(), immediate, showBots, tableLiveHands);
        review = Optional.of(hand);
        return hand;
    }

    public void showCards(String playerId) {
        ReviewedHand hand = requireDisclosureReview();
        hand.showCards(playerId);
        updateShowdownClaims(hand);
    }

    public void muckCards(String playerId) {
        ReviewedHand hand = requireDisclosureReview();
        hand.muckCards(playerId);
        updateShowdownClaims(hand);
    }

    private ReviewedHand requireDisclosureReview() {
        requireNoPendingSettlement();
        return review.orElseThrow();
    }

    private void updateShowdownClaims(ReviewedHand hand) {
        if (result.isPresent() && settlement.isEmpty() && hand.nextToShow().isEmpty()) {
            Set<String> withdrawn = hand.withdrawnClaims();
            if (!withdrawn.isEmpty()) {
                result = Optional.of(resolver.resolve(requireMatch(), withdrawn));
            }
        }
    }

    private Set<String> withdrawnClaims() {
        return review.map(ReviewedHand::withdrawnClaims).orElseGet(Set::of);
    }

    public SetupSession() {
        this(new GameInitializer());
    }

    public SetupSession(GameInitializer initializer) {
        this(initializer, new BettingEngine(), new ShowdownResolver());
    }

    public SetupSession(GameInitializer initializer, BettingEngine engine,
            ShowdownResolver resolver) {
        this(initializer, engine, resolver, HandStatistics::start);
    }

    // Recorders must reject invalid observations before modifying their pending collection.
    SetupSession(GameInitializer initializer, BettingEngine engine, ShowdownResolver resolver,
            Function<GameState, Consumer<AcceptedAction>> statisticsFactory) {
        this(initializer, engine, resolver, statisticsFactory, new Random());
    }

    SetupSession(GameInitializer initializer, BettingEngine engine, ShowdownResolver resolver,
            Function<GameState, Consumer<AcceptedAction>> statisticsFactory, Random random) {
        this.continuation = new NextHand(random);
        this.initializer = initializer;
        this.engine = engine;
        this.resolver = resolver;
        this.statisticsFactory = statisticsFactory;
    }

    /**
     * Accepts one request, advances closed rounds and compares a finished hand.
     * Rejection preserves the hand/result/log but conceals private cards.
     * Successful actions enter pending statistics once, after comparison succeeds.
     * @return the one committed action; transitions never invent player actions
     * @throws IllegalStateException before start or after a result
     * @throws IllegalArgumentException for illegal or out-of-turn requests
     * @throws UnsupportedOperationException for actions outside the supported engine scope
     */
    public AcceptedAction submitAction(ActionRequest request) {
        return submitAction(request, false);
    }

    /** Records the fold and the owner's disclosure choice before advancing the board. */
    public AcceptedAction foldAndShow(String id) {
        if (review.isEmpty()) {
            throw new IllegalStateException("Start a reviewed hand before showing a fold.");
        }
        return submitAction(new ActionRequest(id, ActionType.FOLD), true);
    }

    private AcceptedAction submitAction(ActionRequest request, boolean showFold) {
        requireNoPendingSettlement();
        hideCards();
        GameState hand = requireOpenHand();
        BettingResult accepted = engine.apply(hand, request);
        long nextRevision = Math.incrementExact(revision);
        BotTable learned = bots.orElseThrow().after(accepted.getAcceptedAction(),
                engine.getLegalActions(hand), decisionPosition(hand));
        return commitAction(accepted, learned, nextRevision, showFold);
    }

    private AcceptedAction commitAction(BettingResult accepted, BotTable learned,
            long nextRevision, boolean showFold) {
        GameState candidate = advanceClosedRounds(accepted.getState());
        Optional<ShowdownResult> comparison = compareIfFinished(candidate);
        AcceptedAction action = accepted.getAcceptedAction();
        statistics.orElseThrow().accept(action);
        publishAction(candidate, comparison, action);
        recordReviewedAction(action, candidate, comparison.isPresent(), showFold);
        bots = Optional.of(learned);
        revision = nextRevision;
        return action;
    }

    private void recordReviewedAction(AcceptedAction action, GameState candidate,
            boolean terminal, boolean showFold) {
        review.ifPresent(hand -> {
            hand.accepted(action, candidate, terminal, showFold);
            updateShowdownClaims(hand);
        });
    }

    private GameState requireOpenHand() {
        GameState match = requireMatch();
        if (result.isPresent()) {
            throw new IllegalStateException("This hand already has a result.");
        }
        return match;
    }

    private void publishAction(GameState candidate, Optional<ShowdownResult> comparison,
            AcceptedAction action) {
        state = Optional.of(candidate);
        result = comparison;
        acceptedActions.add(action);
        selectActingHuman();
    }

    /**
     * Legacy passive helper: CHECK/CALL bots until a human or result.
     * Uses no opponent cards/equity. Each returned action was committed once.
     * @throws IllegalStateException if no match exists
     */
    public List<AcceptedAction> playBotTurns() {
        GameState match = requireMatch();
        List<AcceptedAction> played = new ArrayList<>();
        while (match.getCurrentActorSeat().isPresent()) {
            Player actor = match.getPlayers()
                    .get(match.getCurrentActorSeat().orElseThrow());
            if (actor.getType() == PlayerType.HUMAN) {
                break;
            }
            played.add(submitAction(new ActionRequest(actor.getId(), passiveBotAction())));
            match = requireMatch();
        }
        selectActingHuman();
        return List.copyOf(played);
    }

    private ActionType passiveBotAction() {
        return getLegalActions().getActions().contains(ActionType.CHECK)
                ? ActionType.CHECK : ActionType.CALL;
    }

    /** Immutable engine options, or empty if no manual or bot decision is available. */
    public LegalActions getLegalActions() {
        if (state.isEmpty()) {
            return LegalActions.none();
        }
        GameState match = state.orElseThrow();
        return engine.getLegalActions(match);
    }

    public Set<ActionType> getAvailableActions() {
        return getLegalActions().getActions();
    }

    /**
     * Retires a human seat from later hands and folds an active participant immediately.
     * Another pending actor keeps their turn. All-in eligibility survives until settlement.
     * @throws IllegalArgumentException if the human is unknown or already departed
     * @throws IllegalStateException if no match exists
     */
    public void quit(String playerId) {
        requireNoPendingSettlement();
        hideCards();
        GameState match = requireMatch();
        if (review.flatMap(ReviewedHand::nextToShow).isPresent()) {
            throw new IllegalStateException("Finish the showdown before leaving.");
        }
        PlayerState departing = requireRemainingHuman(match, playerId);
        long nextRevision = Math.incrementExact(revision);
        if (result.isEmpty() && departing.canAct()) {
            BettingResult folded = engine.foldDepartingPlayer(match, playerId);
            BotTable learned = bots.orElseThrow().afterDeparture(folded.getAcceptedAction());
            commitAction(folded, learned, nextRevision, false);
        }
        departed.add(playerId);
        revision = nextRevision;
        selectActingHuman();
    }

    private PlayerState requireRemainingHuman(GameState match, String playerId) {
        if (hasDeparted(playerId)) {
            throw new IllegalArgumentException("Choose a human player who has not left.");
        }
        return match.getPlayerStates().stream()
                .filter(player -> player.getPlayer().getId().equals(playerId)
                        && player.getPlayer().getType() == PlayerType.HUMAN)
                .findFirst().orElseThrow(() -> new IllegalArgumentException(
                        "Choose a human player who has not left."));
    }

    public boolean hasDeparted(String playerId) { return departed.contains(playerId); }

    /** Comparison snapshot; getSettlement reports whether payment has since completed. */
    public Optional<ShowdownResult> getResult() {
        return review.flatMap(ReviewedHand::nextToShow).isPresent() ? Optional.empty() : result;
    }

    /** Immutable current-hand log, cleared only by a successful restart; excludes blinds. */
    public List<AcceptedAction> getAcceptedActions() { return List.copyOf(acceptedActions); }

    /**
     * Starts a new match with cards hidden. A rejected restart preserves the previous match.
     * @throws IllegalArgumentException unless humanCount is between one and six
     */
    public void start(int humanCount) {
        requireNoPendingSettlement();
        hideCards();
        startMatch(initializer.start(humanCount), Optional.empty());
    }

    private void startMatch(GameState started, Optional<ProfileMatch> binding) {
        Consumer<AcceptedAction> recorder = statisticsFactory.apply(started);
        MatchStatistics fresh = MatchStatistics.start(started);
        BotTable freshBots = BotTable.start(started);
        departed.clear();
        publishStart(started, recorder);
        totals = Optional.of(fresh);
        bots = Optional.of(freshBots);
        revision = 0;
        profileMatch = binding;
        accountTable = Optional.empty();
        tableStopped = false;
    }

    /** Starts a fresh match bound to password-verified local human accounts. */
    public void startProfiles(ProfileService profiles, List<AuthenticatedProfile> humans) {
        requireNoPendingSettlement();
        hideCards();
        ProfileMatch.requireAccounts(profiles, humans);
        GameState started = initializer.start(humans.size());
        ProfileMatch binding = new ProfileMatch(profiles, humans, started);
        startMatch(started, Optional.of(binding));
    }

    /** Public stable bindings; neither credentials nor private cards are included. */
    public Map<String, String> getProfileIds() {
        return accountTable.map(AccountTable::profileIds)
                .orElseGet(() -> profileMatch.map(ProfileMatch::profileIds).orElseGet(Map::of));
    }

    /** Fresh persisted lifetime totals, separate from getStatistics's match-only totals. */
    public Map<String, StatisticsView> getLifetimeStatistics() throws java.io.IOException {
        return profileMatch.isPresent() ? profileMatch.orElseThrow().snapshot() : Map.of();
    }

    private void publishStart(GameState started, Consumer<AcceptedAction> recorder) {
        statistics = Optional.of(recorder);
        state = Optional.of(started);
        result = Optional.empty();
        settlement = Optional.empty();
        acceptedActions.clear();
        review = Optional.empty();
        viewerSeat = 0; // Setup assigns at least one human, starting at seat zero.
    }

    /**
     * Selects a human viewer and conceals cards, even if selection is rejected.
     * @throws IllegalStateException if no match exists
     * @throws IllegalArgumentException if the ID does not identify a human in this match
     */
    public void selectViewer(String playerId) {
        hideCards();
        GameState match = requireMatch();
        Player viewer = match.getPlayers().stream()
                .filter(player -> player.getId().equals(playerId)
                        && canView(player))
                .findFirst().orElseThrow(() ->
                        new IllegalArgumentException("Select a human in this match."));
        viewerSeat = viewer.getSeat();
    }

    /** @throws IllegalStateException if no match exists */
    public void revealCards() {
        if (!canView(requireMatch().getPlayers().get(viewerSeat))) {
            throw new IllegalStateException("Select a remaining human player.");
        }
        cardsRevealed = true;
    }

    /** Conceals private cards; also safe before the first match. */
    public void hideCards() {
        cardsRevealed = false;
    }

    /** Returns immutable display data; empty until a match has been started. */
    public Optional<SetupView> getView() {
        return state.map(match -> new SetupView(match, viewerSeat, cardsRevealed));
    }

    private GameState advanceClosedRounds(GameState candidate) {
        while (shouldAdvanceClosedRound(candidate)) {
            candidate = engine.advanceStreet(candidate);
        }
        return candidate;
    }

    private static boolean shouldAdvanceClosedRound(GameState hand) {
        return hand.getCurrentActorId().isEmpty() && participantCount(hand) > 1
                && hand.getPhase() != GamePhase.SHOWDOWN;
    }

    private static long participantCount(GameState candidate) {
        return candidate.getPlayerStates().stream().filter(PlayerState::isParticipating).count();
    }

    private void selectActingHuman() {
        GameState match = requireMatch();
        List<Player> players = match.getPlayers();
        int actor = match.getCurrentActorSeat().orElse(-1);
        if (actor >= 0 && canView(players.get(actor))) {
            changeViewer(actor);
        } else if (!canView(players.get(viewerSeat))) {
            players.stream().filter(this::canView).findFirst()
                    .ifPresent(player -> changeViewer(player.getSeat()));
        }
    }

    private boolean canView(Player player) {
        return player.getType() == PlayerType.HUMAN && !hasDeparted(player.getId());
    }

    private void changeViewer(int seat) {
        if (seat != viewerSeat) {
            hideCards();
            viewerSeat = seat;
        }
    }

    private Optional<ShowdownResult> compareIfFinished(GameState candidate) {
        if (candidate.getPhase() == GamePhase.SHOWDOWN
                || participantCount(candidate) == 1) {
            return Optional.of(resolver.resolve(candidate));
        }
        return Optional.empty();
    }

    /**
     * Pays a finished hand after any profile save succeeds; failure remains retryable.
     * @throws java.io.UncheckedIOException if lifetime storage fails before publication
     */
    public Settlement settleHand() {
        PreparedSettlement prepared = prepareSettlement();
        prepared.save();
        return publishSettlement(prepared);
    }

    /** Saves on the worker and publishes on the session's owner thread. */
    public void settleHand(Executor worker, Executor owner, Consumer<Boolean> finished) {
        PreparedSettlement prepared = prepareSettlement();
        if (prepared.getHandCompletion().isEmpty() && profileMatch.isEmpty()) {
            prepared.save();
            publishSettlement(prepared);
            finished.accept(true);
            return;
        }
        CompletableFuture<Void> save = CompletableFuture.runAsync(prepared::save, worker);
        savingSettlement = true;
        save.whenCompleteAsync((ignored, failure) -> finishSettlement(
                prepared, Optional.ofNullable(failure).isEmpty(), finished), owner);
    }

    private void finishSettlement(PreparedSettlement prepared, boolean saved,
            Consumer<Boolean> finished) {
        savingSettlement = false;
        if (saved) {
            publishSettlement(prepared);
        }
        finished.accept(saved);
    }

    private void requireNoSettlementSave() {
        if (savingSettlement) {
            hideCards();
            throw new IllegalStateException("Wait for the completed hand to save.");
        }
    }

    /** Continues a settled match with stable identities, carried stacks and fresh private cards. */
    public void nextHand() {
        requireNoPendingSettlement();
        hideCards();
        if (!canStartNextHand()) {
            throw new IllegalStateException(
                    "Pay the hand and check the next roster before dealing.");
        }
        long nextRevision = Math.incrementExact(revision);
        GameState previous = requireMatch();
        GameState dealt = dealNextHand(previous);
        GameState started = advanceClosedRounds(dealt);
        Optional<ShowdownResult> comparison = compareIfFinished(started);
        Consumer<AcceptedAction> recorder = statisticsFactory.apply(started);
        Optional<AccountTable> nextAccounts = accountTable.map(table -> table.begin(started));
        BotTable nextBots = bots.orElseThrow().reseat(started);
        publishStart(started, recorder);
        accountTable = nextAccounts;
        bots = Optional.of(nextBots);
        result = comparison;
        revision = nextRevision;
        selectActingHuman();
    }

    private GameState dealNextHand(GameState previous) {
        if (accountTable.isEmpty()) {
            return continuation.start(previous, departed);
        }
        AccountTable table = accountTable.orElseThrow();
        List<Player> fundedRoster = table.nextRoster(previous, departed);
        return continuation.dealNextRoster(previous, fundedRoster);
    }

    public Optional<Settlement> getSettlement() { return settlement; }

    /** Immutable completed totals for the current match; no private cards or pending rates. */
    public Map<String, StatisticsView> getStatistics() {
        return totals.map(MatchStatistics::snapshot).orElseGet(Map::of);
    }

    /** Requires a paid hand and two funded seats, including a human at account tables. */
    public boolean canStartNextHand() {
        return !tableStopped && settlement.isPresent()
                && accountTable.map(table -> table.canContinue(requireMatch(), departed))
                        .orElseGet(() -> fundedPlayers().size() > 1);
    }

    /** A paid match has a winner only when one player owns the full configured chip total. */
    public Optional<Player> getMatchWinner() {
        if (accountTable.isPresent() || settlement.isEmpty()) {
            return Optional.empty();
        }
        GameState paid = requireMatch();
        return paid.getPlayers().stream().filter(player -> player.getChipStack()
                == paid.getConfig().getInitialTotalChips()).findFirst();
    }

    private List<Player> fundedPlayers() {
        return requireMatch().getPlayers().stream()
                .filter(player -> player.getChipStack() > 0 && !hasDeparted(player.getId()))
                .collect(java.util.stream.Collectors.toList());
    }

    /** Captures only immutable public data and this bot's own cards, without changing play. */
    public Optional<BotTurn> getBotTurn(int trials) {
        requireTrials(trials);
        return state.filter(this::hasActingBot)
                .map(hand -> bots.orElseThrow().capture(hand, engine.getLegalActions(hand),
                        revision, trials));
    }

    private static void requireTrials(int trials) {
        if (trials < 1 || trials > EquityRequest.MAX_SIMULATIONS) {
            throw new IllegalArgumentException("Use a bounded positive simulation count.");
        }
    }

    private boolean hasActingBot(GameState hand) {
        return hand.getCurrentActorSeat().isPresent()
                && hand.getPlayers().get(hand.getCurrentActorSeat().orElseThrow())
                        .getType() == PlayerType.BOT;
    }

    /** Stale asynchronous output is ignored before it can hide cards or affect statistics. */
    public boolean applyBotDecision(BotTurn turn, ActionRequest action) {
        if (!isCurrentBotTurn(turn)) {
            return false;
        }
        submitAction(action);
        return true;
    }

    @Override
    public boolean isCurrentBotTurn(BotTurn turn) {
        if (state.isEmpty()) {
            return false;
        }
        GameState hand = state.orElseThrow();
        return bots.orElseThrow().matches(turn.getMatchId()) && revision == turn.getRevision()
                && hand.getHandId().equals(turn.getView().getHandId())
                && hand.getCurrentActorId().filter(turn.getView().getViewerId()::equals)
                        .isPresent();
    }

    public Map<String, OpponentBeliefs> getBotBeliefs(String botId) {
        return bots.orElseThrow(() -> new IllegalStateException("Start a match first."))
                .snapshot(botId);
    }

    public void invalidateBotTurns() {
        revision = Math.incrementExact(revision);
    }

    /** Refreshes the private handoff; quit already commits departure folds immediately. */
    public List<AcceptedAction> playDepartureTurns() {
        if (state.isPresent()) {
            selectActingHuman();
        }
        return List.of();
    }

    private static boolean decisionPosition(GameState hand) {
        Set<Integer> active = hand.getPlayerStates().stream().filter(PlayerState::canAct)
                .map(player -> player.getPlayer().getSeat())
                .collect(java.util.stream.Collectors.toSet());
        return hand.getPositions().isInPosition(hand.getCurrentActorSeat().orElseThrow(), active,
                hand.getPhase() == GamePhase.PREFLOP);
    }

    /**
     * Starts with min(1,000, balance) per human; selected balances must be at least 400.
     * @throws java.io.UncheckedIOException if balances cannot be read
     */
    public void startTable(ProfileService profiles, List<AuthenticatedProfile> humans,
            TableAccountStore store) {
        startAccountTable(profiles, humans, store, Optional.empty());
    }

    /** Starts with chosen 400+ buy-ins, keyed by account ID and bounded by available balances. */
    public void startTable(ProfileService profiles, List<AuthenticatedProfile> humans,
            TableAccountStore store, Map<String, Long> buyIns) {
        startAccountTable(profiles, humans, store, Optional.of(Map.copyOf(buyIns)));
    }

    private void startAccountTable(ProfileService profiles, List<AuthenticatedProfile> humans,
            TableAccountStore store, Optional<Map<String, Long>> buyIns) {
        startAccountTable(profiles, humans, store, buyIns, Optional.empty());
    }

    /** Opens a default buy-in table using balances read by the desktop's profile worker. */
    public void startTableWithLoadedBalances(ProfileService profiles,
            List<AuthenticatedProfile> humans, TableAccountStore store,
            Map<String, Long> balances) {
        startAccountTable(profiles, humans, store, Optional.empty(),
                Optional.of(Map.copyOf(balances)));
    }

    /** Opens a table using the desktop worker's balances and one buy-in per account. */
    public void startTableWithLoadedBalances(ProfileService profiles,
            List<AuthenticatedProfile> humans, TableAccountStore store,
            Map<String, Long> balances, Map<String, Long> buyIns) {
        Optional<Map<String, Long>> chosenBuyIns = Optional.of(Map.copyOf(buyIns));
        Optional<Map<String, Long>> savedBalances = Optional.of(Map.copyOf(balances));
        startAccountTable(profiles, humans, store, chosenBuyIns, savedBalances);
    }

    private void startAccountTable(ProfileService profiles, List<AuthenticatedProfile> humans,
            TableAccountStore store, Optional<Map<String, Long>> buyIns,
            Optional<Map<String, Long>> loadedBalances) {
        startAccountTable(profiles, humans, store, buyIns, loadedBalances,
                GameSetup.firstSeats(humans.size()));
    }

    /** Authenticated occupants are bound in physical seat order regardless of join order. */
    public void startSeatedTable(ProfileService profiles, Map<Integer, AuthenticatedProfile> seats,
            TableAccountStore store, Map<String, Long> buyIns) {
        List<AuthenticatedProfile> humans = List.copyOf(new TreeMap<>(seats).values());
        startAccountTable(profiles, humans, store, Optional.of(Map.copyOf(buyIns)),
                Optional.empty(), seats.keySet());
    }

    private void startAccountTable(ProfileService profiles, List<AuthenticatedProfile> humans,
            TableAccountStore store, Optional<Map<String, Long>> buyIns,
            Optional<Map<String, Long>> loadedBalances, Set<Integer> seats) {
        requireNoPendingSettlement();
        hideCards();
        ProfileMatch.requireAccounts(profiles, humans);
        GameState initial = initializer.start(seats);
        ProfileMatch binding = new ProfileMatch(profiles, humans, initial);
        Map<String, String> accounts = binding.profileIds();
        AccountTable table = loadedBalances.map(balances ->
                AccountTable.open(store, accounts, initial, balances))
                .orElseGet(() -> AccountTable.open(store, accounts, initial));
        Map<String, Long> choices = buyIns.orElseGet(table::defaultBuyIns);
        List<Player> fundedRoster = table.openingRoster(initial, choices);
        GameState openingDeal = continuation.dealOpeningRoster(initial, fundedRoster);
        GameState started = advanceClosedRounds(openingDeal);
        AccountTable startedTable = table.begin(started);
        Optional<ShowdownResult> comparison = compareIfFinished(started);
        startMatch(started, Optional.of(binding));
        accountTable = Optional.of(startedTable);
        result = comparison;
        selectActingHuman();
    }

    /** Immutable totals and reserved funds, keyed by persistent account ID. */
    public Map<String, TableFunds> getTableFunds() {
        return accountTable.map(table ->
                table.displayedFunds(requireMatch(), departed, tableStopped)).orElseGet(Map::of);
    }

    /** Per-account session gains include former seats; buy-ins and top-ups are excluded. */
    public Map<String, Long> getSessionNetChanges() {
        return accountTable.map(AccountTable::sessionNetChanges).orElseGet(Map::of);
    }

    /** Freezes payment for background saving; mutations wait until owner-thread publication. */
    public PreparedSettlement prepareSettlement() {
        hideCards();
        requireNoSettlementSave();
        if (pendingSettlement.isPresent()) {
            return pendingSettlement.orElseThrow();
        }
        GameState hand = requireMatch();
        long nextRevision = Math.incrementExact(revision);
        Settlement paid = payoutService.settle(hand, withdrawnClaims());
        MatchStatistics delta = completedStatistics(hand, paid);
        Optional<HandCompletion> completion = accountTable.map(table ->
                table.completion(paid.getState(), delta.completedSnapshots()));
        Optional<AccountTable> next = accountTable.map(table ->
                table.afterPayment(completion.orElseThrow(), paid));
        MatchStatistics totalsAfterHand = totals.orElseThrow().addHand(delta);
        Runnable writeSettlement = settlementWriter(delta, completion);

        PreparedSettlement prepared = new PreparedSettlement(
                paid, totalsAfterHand, next, completion, writeSettlement, nextRevision);
        pendingSettlement = Optional.of(prepared);
        return prepared;
    }

    private MatchStatistics completedStatistics(GameState hand, Settlement paid) {
        return MatchStatistics.start(hand).complete(hand, paid, acceptedActions);
    }

    private Runnable settlementWriter(MatchStatistics delta, Optional<HandCompletion> completion) {
        if (accountTable.isPresent()) {
            AccountTable table = accountTable.orElseThrow();
            HandCompletion hand = completion.orElseThrow();
            return () -> table.save(hand);
        }
        Optional<ProfileMatch> binding = profileMatch;
        return () -> binding.ifPresent(profile -> profile.save(delta));
    }

    /** Publishes a successfully saved token on this session's owner thread; performs no I/O. */
    public Settlement publishSettlement(PreparedSettlement prepared) {
        requireNoSettlementSave();
        if (pendingSettlement.isEmpty() || pendingSettlement.orElseThrow() != prepared
                || !prepared.isSaved()) {
            throw new IllegalStateException("Save this session's prepared settlement first.");
        }
        state = Optional.of(prepared.paid().getState());
        accountTable = prepared.nextAccounts();
        totals = Optional.of(prepared.completed());
        settlement = Optional.of(prepared.paid());
        revision = prepared.nextRevision();
        pendingSettlement = Optional.empty();
        review.ifPresent(hand -> hand.paid(prepared.paid()));
        return prepared.paid();
    }

    /** Prepares verified account changes without storage access or session publication. */
    public HandCompletion prepareHandCompletion() {
        AccountTable table = requireAccountTable();
        if (pendingSettlement.isPresent()) {
            return pendingSettlement.orElseThrow().getHandCompletion().orElseThrow();
        }
        GameState hand = requireMatch();
        Settlement paid = payoutService.settle(hand, withdrawnClaims());
        MatchStatistics delta = completedStatistics(hand, paid);
        return table.completion(paid.getState(), delta.completedSnapshots());
    }

    /** Reserves existing account funds for the next hand, after payment. */
    public void addTableChips(String accountId, long chips) {
        requireNoPendingSettlement();
        AccountTable table = requireAccountTable();
        if (settlement.isEmpty() || tableStopped) {
            throw new IllegalStateException("Top up between settled hands at an open table.");
        }
        table.addChips(requireMatch(), departed, accountId, chips);
    }

    /** Reloads durable totals after a recovery reward, between settled hands. */
    public void refreshTableBalances() {
        requireNoPendingSettlement();
        AccountTable table = requireAccountTable();
        if (settlement.isEmpty() || tableStopped) {
            throw new IllegalStateException("Refresh balances between settled hands.");
        }
        accountTable = Optional.of(table.refresh(requireMatch(), departed));
    }

    /** Prevents account credits from invalidating an unsettled hand's opening balance. */
    public boolean canRecoverAccount(String accountId) {
        return !getProfileIds().containsValue(accountId) || settlement.isPresent();
    }

    /** Applies an already saved reward to a seated account between hands, without storage I/O. */
    public void applyRecoveredBalance(String accountId, long balance) {
        if (tableStopped || !getTableFunds().containsKey(accountId)) {
            return;
        }
        requireNoPendingSettlement();
        if (settlement.isEmpty()) {
            throw new IllegalStateException("Apply recovery between settled hands.");
        }
        AccountTable table = requireAccountTable();
        accountTable = Optional.of(table.withRecoveredBalance(requireMatch(), departed,
                accountId, balance));
    }

    /** Ends an account-table session between hands. Balances already contain all paid chips. */
    public void endTable() {
        requireNoPendingSettlement();
        requireAccountTable();
        if (settlement.isEmpty()) {
            throw new IllegalStateException("Settle the current hand before leaving the table.");
        }
        hideCards();
        tableStopped = true;
    }

    private AccountTable requireAccountTable() {
        return accountTable.orElseThrow(() ->
                new IllegalStateException("Start an account table first."));
    }

    private void requireNoPendingSettlement() {
        if (pendingSettlement.isPresent()) {
            hideCards();
            throw new IllegalStateException("Finish the prepared settlement before changing play.");
        }
    }

    private GameState requireMatch() {
        return state.orElseThrow(() -> new IllegalStateException("Start a match first."));
    }
}
