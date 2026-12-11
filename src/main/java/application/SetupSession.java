package application;

import bot.learning.OpponentBeliefs;
import domain.model.*;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.function.*;

/** Owns a funded table, its active hand and private-card handoffs on the Java owner thread. */
public final class SetupSession implements BotSession {
    private final GameInitializer initializer;
    private final BettingEngine engine;
    private final ShowdownResolver resolver;
    private final Function<GameState, HandStatistics> statisticsFactory;
    private Optional<SessionHand> currentHand = Optional.empty();
    private SettlementCycle payment = new SettlementCycle();
    private final NextHand continuation;
    private Optional<BotTable> bots = Optional.empty();
    private Optional<FundedTable> fundedTable = Optional.empty();
    private long revision;
    private final PrivateCardHandoff handoff = new PrivateCardHandoff(this::hasDeparted);

    /** Enables ordered disclosure for this newly dealt hand in River Room. */
    public ReviewedHand beginReview(boolean immediate, boolean showBots) {
        return beginReview(immediate, showBots, false);
    }

    public ReviewedHand beginReview(boolean immediate, boolean showBots, boolean tableLiveHands) {
        Set<ReviewedHand.Rule> rules = ReviewedHand.Rule.forTable(immediate, showBots,
                tableLiveHands);
        return beginReview(rules);
    }

    public ReviewedHand beginReview(Set<ReviewedHand.Rule> rules) {
        if (payment.isPaid()) {
            throw new IllegalStateException("Start the review with the deal.");
        }
        return requireHand().beginReview(rules);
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
        return currentReview();
    }

    /** Returns the current deal's review after review has started. */
    public ReviewedHand currentReview() {
        return currentHand.flatMap(SessionHand::review).orElseThrow();
    }

    private void updateShowdownClaims(ReviewedHand hand) {
        SessionHand current = requireHand();
        if (current.result().isEmpty() || payment.isPaid()) {
            return;
        }
        if (hand.nextToShow().isPresent()) {
            return;
        }
        Set<String> withdrawn = hand.withdrawnClaims();
        if (!withdrawn.isEmpty()) {
            current.resolveWithdrawals(resolver, withdrawn);
        }
    }

    public SetupSession() {
        this(new GameInitializer());
    }

    public SetupSession(GameInitializer initializer) {
        this(initializer, new BettingEngine(), new ShowdownResolver());
    }

    public SetupSession(GameInitializer initializer, BettingEngine engine,
            ShowdownResolver resolver) {
        this(initializer, engine, resolver, HandStatistics::new);
    }

    // Recorders must reject invalid observations before modifying their pending collection.
    SetupSession(GameInitializer initializer, BettingEngine engine, ShowdownResolver resolver,
            Function<GameState, HandStatistics> statisticsFactory) {
        this.continuation = new NextHand(initializer::deal);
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
        if (currentHand.flatMap(SessionHand::review).isEmpty()) {
            throw new IllegalStateException("Start a reviewed hand before showing a fold.");
        }
        ActionRequest fold = new ActionRequest(id, ActionType.FOLD);
        return submitAction(fold, true);
    }

    private AcceptedAction submitAction(ActionRequest request, boolean showFold) {
        requireNoPendingSettlement();
        hideCards();
        SessionHand current = requireHand();
        GameState hand = current.openState();
        BettingResult accepted = engine.apply(hand, request);
        long nextRevision = Math.incrementExact(revision);
        BotTable models = bots.orElseThrow();
        AcceptedAction action = accepted.getAcceptedAction();
        LegalActions choices = engine.getLegalActions(hand);
        boolean inPosition = decisionPosition(hand);
        BotTable learned = models.after(action, choices, inPosition);
        return commitAction(accepted, learned, nextRevision, showFold);
    }

    private AcceptedAction commitAction(BettingResult accepted, BotTable learned,
            long nextRevision, boolean showFold) {
        GameState afterAction = accepted.getState();
        GameState candidate = advanceClosedRounds(afterAction);
        Optional<ShowdownResult> comparison = compareIfFinished(candidate);
        AcceptedAction action = accepted.getAcceptedAction();
        SessionHand hand = requireHand();
        hand.accept(action, candidate, comparison);
        handoff.followActor(candidate);
        hand.review().ifPresent(review -> {
            review.accepted(action, showFold);
            boolean handFinished = comparison.isPresent();
            review.advance(candidate, handFinished);
            updateShowdownClaims(review);
        });
        bots = Optional.of(learned);
        revision = nextRevision;
        return action;
    }

    /** Immutable engine options, or empty if no manual or bot decision is available. */
    public LegalActions getLegalActions() {
        return currentHand.map(SessionHand::state).map(engine::getLegalActions)
                .orElseGet(LegalActions::none);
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
        SessionHand hand = requireHand();
        GameState match = hand.state();
        if (hand.awaitsDisclosure()) {
            throw new IllegalStateException("Finish the showdown before leaving.");
        }
        PlayerState departing = requireRemainingHuman(match, playerId);
        long nextRevision = Math.incrementExact(revision);
        if (mustFoldDeparture(hand, departing)) {
            foldDepartingPlayer(match, playerId, nextRevision);
        }
        requireTable().retire(playerId);
        revision = nextRevision;
        handoff.followActor(requireMatch());
    }

    private boolean mustFoldDeparture(SessionHand hand, PlayerState departing) {
        if (hand.result().isPresent()) {
            return false;
        }
        return departing.canAct();
    }

    private void foldDepartingPlayer(GameState match, String playerId, long nextRevision) {
        BettingResult folded = engine.foldDepartingPlayer(match, playerId);
        BotTable models = bots.orElseThrow();
        AcceptedAction action = folded.getAcceptedAction();
        BotTable learned = models.afterDeparture(action);
        commitAction(folded, learned, nextRevision, false);
    }

    private PlayerState requireRemainingHuman(GameState match, String playerId) {
        if (hasDeparted(playerId)) {
            throw new IllegalArgumentException("Choose a human player who has not left.");
        }
        Optional<PlayerState> seated = match.getPlayerStates().stream()
                .filter(seat -> matchesHumanSeat(seat, playerId))
                .findFirst();
        return seated.orElseThrow(() -> new IllegalArgumentException(
                "Choose a human player who has not left."));
    }

    private boolean matchesHumanSeat(PlayerState seat, String playerId) {
        Player player = seat.getPlayer();
        if (!player.getId().equals(playerId)) {
            return false;
        }
        return player.getType() == PlayerType.HUMAN;
    }

    public boolean hasDeparted(String playerId) {
        return fundedTable.map(table -> table.hasDeparted(playerId)).orElse(false);
    }

    /** Comparison snapshot; getSettlement reports whether payment has since completed. */
    public Optional<ShowdownResult> getResult() {
        return currentHand.filter(hand -> !hand.awaitsDisclosure()).flatMap(SessionHand::result);
    }

    /** Immutable current-hand log, cleared only by a successful restart; excludes blinds. */
    public List<AcceptedAction> getAcceptedActions() {
        return currentHand.map(SessionHand::actions).orElseGet(List::of);
    }

    /** Original pre-blind chip stacks for the current deal, keyed by player ID. */
    public Map<String, Long> getOpeningStacks() {
        return requireHand().openingStacks();
    }

    /** Opens a funded table with one authenticated account per selected physical seat. */
    public void startSeatedTable(ProfileService profiles, Map<Integer, AuthenticatedProfile> seats,
            TableAccountStore store, Map<String, Long> buyIns) {
        requireNoPendingSettlement();
        hideCards();
        Map<String, Long> chosenBuyIns = Map.copyOf(buyIns);
        AuthenticatedSeats authenticated = new AuthenticatedSeats(profiles, seats);

        Set<Integer> humanSeats = seats.keySet();
        GameState initial = initializer.prepareTable(humanSeats);
        Map<String, String> accountIdsByPlayer = authenticated.bind(initial);
        AccountTable table = AccountTable.open(store, accountIdsByPlayer, initial);
        GameState started = dealOpeningHand(initial, table, chosenBuyIns);
        AccountTable startedTable = table.begin(started);
        Optional<ShowdownResult> comparison = compareIfFinished(started);

        publishOpening(started, startedTable, comparison);
    }

    private GameState dealOpeningHand(GameState initial, AccountTable table,
            Map<String, Long> buyIns) {
        List<Player> roster = table.openingRoster(initial, buyIns);
        GameState dealt = continuation.dealOpeningRoster(initial, roster);
        return advanceClosedRounds(dealt);
    }

    private void publishOpening(GameState started, AccountTable table,
            Optional<ShowdownResult> comparison) {
        HandStatistics statistics = statisticsFactory.apply(started);
        SessionHand hand = new SessionHand(started, statistics, comparison);
        FundedTable fresh = new FundedTable(table, started);
        BotTable freshBots = BotTable.start(started);

        publishStart(hand);
        fundedTable = Optional.of(fresh);
        bots = Optional.of(freshBots);
        revision = 0;
        handoff.followActor(started);
    }

    /** Public stable bindings; neither credentials nor private cards are included. */
    public Map<String, String> getProfileIds() {
        return fundedTable.map(table -> table.accounts().profileIds()).orElseGet(Map::of);
    }

    private void publishStart(SessionHand hand) {
        currentHand = Optional.of(hand);
        payment = new SettlementCycle();
        handoff.beginHand();
    }

    /**
     * Selects a human viewer and conceals cards, even if selection is rejected.
     * @throws IllegalStateException if no match exists
     * @throws IllegalArgumentException if the ID does not identify a human in this match
     */
    public void selectViewer(String playerId) {
        handoff.select(requireMatch(), playerId);
    }

    /** @throws IllegalStateException if no match exists */
    public void revealCards() {
        handoff.reveal(requireMatch());
    }

    /** Conceals private cards; also safe before the first match. */
    public void hideCards() {
        handoff.hide();
    }

    /** Returns immutable display data; empty until a match has been started. */
    public Optional<SetupView> getView() {
        return currentHand.map(SessionHand::state).map(handoff::view);
    }

    private GameState advanceClosedRounds(GameState candidate) {
        while (shouldAdvanceClosedRound(candidate)) {
            candidate = engine.advanceStreet(candidate);
        }
        return candidate;
    }

    private boolean shouldAdvanceClosedRound(GameState hand) {
        if (hand.getCurrentActorId().isPresent()) {
            return false;
        }
        if (participantCount(hand) <= 1) {
            return false;
        }
        return hand.getPhase() != GamePhase.SHOWDOWN;
    }

    private long participantCount(GameState candidate) {
        return candidate.getPlayerStates().stream().filter(PlayerState::isParticipating).count();
    }

    private Optional<ShowdownResult> compareIfFinished(GameState candidate) {
        if (canCompare(candidate)) {
            ShowdownResult comparison = resolver.resolve(candidate);
            return Optional.of(comparison);
        }
        return Optional.empty();
    }

    private boolean canCompare(GameState hand) {
        if (hand.getPhase() == GamePhase.SHOWDOWN) {
            return true;
        }
        return participantCount(hand) == 1;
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
        payment.saveAsync(worker, owner, saved -> {
            if (saved) {
                publishSettlement(prepared);
            }
            finished.accept(saved);
        });
    }

    private void requireNoSettlementSave() {
        if (payment.isSaving()) {
            hideCards();
            throw new IllegalStateException("Wait for the completed hand to save.");
        }
    }

    /** Continues a settled match with stable identities, carried stacks and fresh private cards. */
    public void nextHand() {
        requireNoPendingSettlement();
        hideCards();
        requireNextHand();
        long nextRevision = Math.incrementExact(revision);
        FundedTable table = requireTable();
        GameState started = dealNextHand(table);
        publishNextHand(started, table, nextRevision);
    }

    private void requireNextHand() {
        if (!canStartNextHand()) {
            throw new IllegalStateException(
                    "Pay the hand and check the next roster before dealing.");
        }
    }

    private GameState dealNextHand(FundedTable table) {
        GameState previous = requireMatch();
        List<Player> roster = table.nextRoster(previous);
        GameState dealt = continuation.dealNextRoster(previous, roster);
        return advanceClosedRounds(dealt);
    }

    private void publishNextHand(GameState started, FundedTable table, long nextRevision) {
        Optional<ShowdownResult> comparison = compareIfFinished(started);
        HandStatistics statistics = statisticsFactory.apply(started);
        SessionHand hand = new SessionHand(started, statistics, comparison);
        AccountTable currentAccounts = table.accounts();
        AccountTable nextAccounts = currentAccounts.begin(started);
        BotTable currentBots = bots.orElseThrow();
        BotTable nextBots = currentBots.reseat(started);

        publishStart(hand);
        table.beginHand(nextAccounts);
        bots = Optional.of(nextBots);
        revision = nextRevision;
        handoff.followActor(requireMatch());
    }

    public Optional<Settlement> getSettlement() { return payment.published(); }

    /** Immutable completed totals for the current match; no private cards or pending rates. */
    public Map<String, StatisticsView> getStatistics() {
        return fundedTable.map(FundedTable::statistics).orElseGet(Map::of);
    }

    /** Requires a paid hand and two funded seats, including a human. */
    public boolean canStartNextHand() {
        if (!payment.isPaid()) {
            return false;
        }
        FundedTable table = requireTable();
        GameState paid = requireMatch();
        return table.canContinue(paid);
    }

    /** Captures only immutable public data and this bot's own cards, without changing play. */
    public Optional<BotTurn> getBotTurn(int trials) {
        BotTurnCapture.requireTrials(trials);
        Optional<GameState> actingHand = currentHand.map(SessionHand::state)
                .filter(this::hasActingBot);
        return actingHand.map(hand -> captureBotTurn(hand, trials));
    }

    private BotTurn captureBotTurn(GameState hand, int trials) {
        BotTable models = bots.orElseThrow();
        BotTurnCapture capture = new BotTurnCapture(models, revision);
        LegalActions choices = engine.getLegalActions(hand);
        return capture.capture(hand, choices, trials);
    }

    private boolean hasActingBot(GameState hand) {
        OptionalInt actorSeat = hand.getCurrentActorSeat();
        if (actorSeat.isEmpty()) {
            return false;
        }
        List<Player> players = hand.getPlayers();
        int seat = actorSeat.orElseThrow();
        Player actor = players.get(seat);
        return actor.getType() == PlayerType.BOT;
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
        if (currentHand.isEmpty()) {
            return false;
        }
        GameState hand = requireMatch();
        BotTurn.Decision decision = turn.decision();
        BotTable models = bots.orElseThrow();
        String matchId = models.getMatchId();
        return decision.isCurrent(matchId, revision, hand);
    }

    public Map<String, OpponentBeliefs> getBotBeliefs(String botId) {
        BotTable models = bots.orElseThrow(() ->
                new IllegalStateException("Start a match first."));
        return models.snapshot(botId);
    }

    public void invalidateBotTurns() {
        revision = Math.incrementExact(revision);
    }

    /** Refreshes the private handoff; quit already commits departure folds immediately. */
    @Override
    public void refreshPrivateHandoff() {
        currentHand.map(SessionHand::state).ifPresent(handoff::followActor);
    }

    private boolean decisionPosition(GameState hand) {
        Set<Integer> active = actingSeats(hand);
        HandPositions positions = hand.getPositions();
        int actor = hand.getCurrentActorSeat().orElseThrow();
        boolean preflop = hand.getPhase() == GamePhase.PREFLOP;
        return positions.isInPosition(actor, active, preflop);
    }

    private Set<Integer> actingSeats(GameState hand) {
        Set<Integer> seats = new HashSet<>();
        for (PlayerState state : hand.getPlayerStates()) {
            if (state.canAct()) {
                Player player = state.getPlayer();
                seats.add(player.getSeat());
            }
        }
        return seats;
    }

    /** Immutable totals and reserved funds, keyed by persistent account ID. */
    public Map<String, TableFunds> getTableFunds() {
        return fundedTable.map(table -> table.funds(requireMatch())).orElseGet(Map::of);
    }

    /** Per-account session gains include former seats; buy-ins and top-ups are excluded. */
    public Map<String, Long> getSessionNetChanges() {
        return fundedTable.map(table -> table.accounts().sessionNetChanges()).orElseGet(Map::of);
    }

    /** Freezes payment for background saving; mutations wait until owner-thread publication. */
    public PreparedSettlement prepareSettlement() {
        hideCards();
        requireNoSettlementSave();
        return payment.prepare(this::newSettlement);
    }

    private PreparedSettlement newSettlement() {
        SessionHand hand = requireHand();
        long nextRevision = Math.incrementExact(revision);
        HandPayment handPayment = hand.payment();
        FundedTable table = requireTable();
        return table.prepare(handPayment, nextRevision);
    }

    /** Publishes a successfully saved token on this session's owner thread; performs no I/O. */
    public Settlement publishSettlement(PreparedSettlement prepared) {
        requireNoSettlementSave();
        Settlement paid = payment.publish(prepared);
        requireTable().publishPayment(prepared);
        revision = prepared.nextRevision();
        requireHand().paid(paid);
        return paid;
    }

    /** Prepares verified account changes without storage access or session publication. */
    public HandCompletion prepareHandCompletion() {
        FundedTable table = requireTable();
        Optional<HandCompletion> pending = payment.pending().map(PreparedSettlement::completion);
        if (pending.isPresent()) {
            return pending.orElseThrow();
        }
        HandPayment preview = requireHand().payment();
        AccountTable accounts = table.accounts();
        return preview.completionFor(accounts);
    }

    /** Reserves existing account funds for the next hand, after payment. */
    public void addTableChips(String accountId, long chips) {
        requireNoPendingSettlement();
        FundedTable table = requireTable();
        if (!payment.isPaid() || table.isStopped()) {
            throw new IllegalStateException("Top up between settled hands at an open table.");
        }
        table.addChips(requireMatch(), accountId, chips);
    }

    /** Reloads durable totals after a recovery reward, between settled hands. */
    public void refreshTableBalances() {
        requireNoPendingSettlement();
        FundedTable table = requireTable();
        if (!payment.isPaid() || table.isStopped()) {
            throw new IllegalStateException("Refresh balances between settled hands.");
        }
        table.refresh(requireMatch());
    }

    /** Prevents account credits from invalidating an unsettled hand's opening balance. */
    public boolean canRecoverAccount(String accountId) {
        Map<String, String> accountIdsByPlayer = getProfileIds();
        if (!accountIdsByPlayer.containsValue(accountId)) {
            return true;
        }
        return payment.isPaid();
    }

    /** Applies an already saved reward to a seated account between hands, without storage I/O. */
    public void applyRecoveredBalance(String accountId, long balance) {
        Optional<FundedTable> eligible = fundedTable.filter(
                table -> table.acceptsRecovery(requireMatch(), accountId));
        if (eligible.isEmpty()) {
            return;
        }
        requireNoPendingSettlement();
        if (!payment.isPaid()) {
            throw new IllegalStateException("Apply recovery between settled hands.");
        }
        FundedTable table = eligible.orElseThrow();
        GameState paid = requireMatch();
        table.recover(paid, accountId, balance);
    }

    /** Ends an account-table session between hands. Balances already contain all paid chips. */
    public void endTable() {
        requireNoPendingSettlement();
        FundedTable table = requireTable();
        if (!payment.isPaid()) {
            throw new IllegalStateException("Settle the current hand before leaving the table.");
        }
        hideCards();
        table.close();
    }

    private FundedTable requireTable() {
        return fundedTable.orElseThrow(() ->
                new IllegalStateException("Start an account table first."));
    }

    private void requireNoPendingSettlement() {
        if (payment.pending().isPresent()) {
            hideCards();
            throw new IllegalStateException("Finish the prepared settlement before changing play.");
        }
    }

    private GameState requireMatch() {
        return requireHand().state();
    }

    private SessionHand requireHand() {
        return currentHand.orElseThrow(() -> new IllegalStateException("Start a match first."));
    }
}
