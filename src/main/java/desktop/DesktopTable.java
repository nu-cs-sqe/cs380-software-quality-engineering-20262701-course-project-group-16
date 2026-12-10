package desktop;

import application.BotController;
import application.BotScheduler;
import application.ProfileService;
import application.ReviewedHand;
import application.SetupSession;
import application.SetupView;
import application.TableAccountStore;
import domain.model.ActionRequest;
import domain.model.ActionType;
import domain.model.Player;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/** Single-owner table. Every state-changing request identifies its observed hand and revision. */
final class DesktopTable {
    private enum Payment { IDLE, SAVING, FAILED, BLOCKED }

    private final SetupSession session = new SetupSession();
    private final BotController bots;
    private final ProfileService profiles;
    private final TableAccountStore store;
    private final DesktopAccounts accounts;
    private final Executor storage;
    private final Executor tableOwner;
    private Payment payment = Payment.IDLE;
    private boolean stopping;
    private boolean open;
    private boolean immediate;
    private boolean tableLiveHands;
    private boolean shared;
    private Optional<String> owner = Optional.empty();
    private boolean showBots;
    private Optional<ReviewedHand> review = Optional.empty();
    private final List<Map<String, Object>> pastHands = new ArrayList<>();
    private long revision;
    private long handNumber;
    private int reportedActions;
    private final String engineId = UUID.randomUUID().toString();
    private long snapshotSequence;
    private boolean projectedDealAuthorization;
    private Optional<Map<String, Object>> publicSnapshot = Optional.empty();
    private Optional<String> projectedOwner = Optional.empty();
    private Map<String, String> before = Map.of();

    DesktopTable(ProfileService profiles, TableAccountStore store, DesktopAccounts accounts,
            BotScheduler scheduler, Executor storage, Executor tableOwner) {
        this.profiles = profiles;
        this.store = store;
        this.accounts = accounts;
        this.storage = storage;
        this.tableOwner = tableOwner;
        bots = new BotController(session, scheduler, this::botStateChanged);
    }

    Map<String, Object> start(DesktopRequest request) {
        if (open) {
            throw new IllegalStateException("End the current table first.");
        }
        immediate = request.flag("immediateFold");
        showBots = request.flag("showBots");
        tableLiveHands = !request.flag("manualShowdown");
        seatAccounts(request);
        pastHands.clear();
        open = true;
        handNumber = 0;
        beginHand();
        revision++;
        invalidateSnapshot();
        bots.resume();
        settleIfEligible();
        return state();
    }

    private void seatAccounts(DesktopRequest request) {
        DesktopLobby roster = DesktopLobby.forStart(request, accounts);
        session.startSeatedTable(profiles, roster.humans(), store, roster.buyIns());
        shared = roster.humans().size() > 1;
        owner = shared ? Optional.empty() : roster.buyIns().keySet().stream().findFirst();
    }

    Map<String, Object> lobby(DesktopRequest request) throws IOException {
        if (open) {
            throw new IllegalStateException("End the current table first.");
        }
        return DesktopLobby.forPreview(request, accounts).preview(store);
    }

    private void beginHand() {
        if (shared) {
            owner = Optional.empty();
        }
        review = Optional.of(session.beginReview(immediate, showBots, tableLiveHands));
        handNumber++;
        reportedActions = 0;
        payment = Payment.IDLE;
        SetupView view = view();
        Map<String, String> stacks = new LinkedHashMap<>();
        for (Player player : view.getPlayers()) {
            long invested = view.getHandContribution(player.getSeat());
            long opening = Math.addExact(player.getChipStack(), invested);
            stacks.put(player.getId(), Long.toString(opening));
        }
        before = Map.copyOf(stacks);
    }

    private boolean hasSignedInSeat() {
        return session.getProfileIds().values().stream().anyMatch(accounts::active);
    }

    Map<String, Object> state() {
        requireOpen();
        Optional<String> activeOwner = owner.filter(accounts::active);
        boolean dealAuthorized = session.getSettlement().isPresent() && hasSignedInSeat();
        if (!projectedOwner.equals(activeOwner) || projectedDealAuthorization != dealAuthorized) {
            projectedDealAuthorization = dealAuthorized;
            projectedOwner = activeOwner;
            invalidateSnapshot();
        }
        if (publicSnapshot.isEmpty()) {
            publicSnapshot = Optional.of(buildSnapshot());
        }
        return publicSnapshot.orElseThrow();
    }

    Map<String, Object> observe(DesktopRequest request) {
        Map<String, Object> current = state();
        if (request.has("sequence") && engineId.equals(request.text("engineId"))
                && snapshotSequence == request.number("sequence")) {
            return Map.of("unchanged", true);
        }
        return current;
    }

    Map<String, Object> openTable() {
        return open ? Map.of("game", state()) : Map.of();
    }

    private Map<String, Object> buildSnapshot() {
        DesktopSnapshot snapshot = new DesktopSnapshot(session, accounts);
        Map<String, Object> response =
                snapshot.render(revision, handNumber, before, projectedDealAuthorization);
        ReviewedHand hand = review.orElseThrow();
        response.put("visibility", hand.visibility());
        response.put("shown", hand.shown());
        response.put("events", hand.events());
        response.put("winningCards", hand.winningCards());
        projectedOwner.ifPresent(id -> response.put("privateOwner", id));
        response.put("categories", hand.categories());
        response.put("folded", hand.folded());
        hand.nextToShow().ifPresent(id -> response.put("showActor", id));
        response.put("immediateFold", immediate);
        Map<String, Object> runout = hand.runout();
        if (!runout.isEmpty()) {
            response.put("runout", runout);
        }
        response.put("mode", shared ? "SHARED" : "SOLO");
        response.put("capacity", view().getPlayers().size());
        response.put("seatOptions", seatOptions(hand));
        response.put("lifecycle", lifecycle());
        response.put("engineId", engineId);
        response.put("sequence", snapshotSequence);
        response.put("botsPaused", bots.isPaused());
        bots.getFailure().ifPresent(failure -> response.put("botFailure", failure.name()));
        return Map.copyOf(response);
    }

    private Map<String, Object> seatOptions(ReviewedHand hand) {
        Map<String, Object> options = new LinkedHashMap<>();
        boolean mayLeave = payment == Payment.IDLE && hand.nextToShow().isEmpty();
        Map<String, ReviewedHand.Visibility> visibility = hand.visibility();
        for (String playerId : session.getProfileIds().keySet()) {
            boolean dealt = visibility.containsKey(playerId);
            Map<String, Object> seat = new LinkedHashMap<>();
            seat.put("canInspect", dealt);
            seat.put("canLeave", mayLeave && !session.hasDeparted(playerId));
            if (payment == Payment.IDLE) {
                hand.disclosure(playerId)
                        .ifPresent(choice -> seat.put("disclosure", choice.name()));
            }
            options.put(playerId, Map.copyOf(seat));
        }
        return Map.copyOf(options);
    }

    private void invalidateSnapshot() {
        snapshotSequence++;
        publicSnapshot = Optional.empty();
    }

    private String lifecycle() {
        if (session.getSettlement().isPresent()) {
            return "PAID";
        }
        switch (payment) {
            case SAVING:
                return "SETTLEMENT_PENDING";
            case FAILED:
                return "SETTLEMENT_FAILED";
            case BLOCKED:
                return "SETTLEMENT_BLOCKED";
            default:
                break;
        }
        if (bots.getFailure().isPresent()) {
            return "BOT_FAILED";
        }
        if (bots.isThinking()) {
            return "BOT_THINKING";
        }
        if (review.orElseThrow().nextToShow().isPresent()) {
            return "AWAITING_DISCLOSURE";
        }
        return "AWAITING_ACTION";
    }

    Map<String, Object> hide() {
        if (shared) {
            owner = Optional.empty();
        }
        return state();
    }

    Map<String, Object> handle(String operation, DesktopRequest request)
            throws IOException, GeneralSecurityException {
        if (operation.equals("pauseBots") || operation.equals("resumeBots")) {
            requireHand(request);
            if (operation.equals("pauseBots")) {
                bots.pause();
            } else {
                bots.resume();
            }
            invalidateSnapshot();
            return state();
        }
        requireCurrent(request);
        Optional<String> previous = expectedHuman();
        switch (operation) {
            case "history":
                return histories();
            case "switchOwner":
                switchOwner(request);
                return state();
            case "handoff":
                showdownHandoff(request);
                return state();
            case "inspect":
                return inspect(request);
            case "wagerQuote":
                return wagerQuote(request);
            case "disclose":
                disclose(request);
                break;
            case "reveal":
                return reveal(request);
            case "foldAndShow":
                session.foldAndShow(authorizedActor(request));
                break;
            case "act":
                String actor = authorizedActor(request);
                ActionRequest action = bettingIntent(request, actor);
                session.submitAction(action);
                break;
            case "retryBot":
                if (bots.getFailure().isEmpty()) {
                    throw new IllegalStateException("The current bot has not failed.");
                }
                bots.advance();
                return state();
            case "quit":
                session.quit(playerFor(request.text("accountId")));
                break;
            case "retrySettlement":
                if (payment != Payment.FAILED) {
                    throw new IllegalStateException("The current payment has not failed.");
                }
                saveSettlement();
                return state();
            case "next":
                startNextHand();
                break;
            case "topup":
                String id = request.text("accountId");
                playerFor(id);
                session.addTableChips(id, request.chips("amount"));
                break;
            case "end":
                closeTable();
                return Map.of();
            default:
                throw new IllegalArgumentException("Unknown desktop operation.");
        }
        lockPreviousOwnerOnHandoff(previous);
        reportedActions = session.getAcceptedActions().size();
        revision++;
        invalidateSnapshot();
        bots.continuePlay();
        settleIfEligible();
        return state();
    }

    private Optional<String> expectedHuman() {
        if (!shared) {
            return Optional.empty();
        }
        Map<String, String> bindings = session.getProfileIds();
        Optional<String> showing = review.flatMap(ReviewedHand::nextToShow);
        if (showing.isPresent()) {
            return showing.map(bindings::get);
        }
        SetupView current = view();
        int seat = current.getCurrentActorSeat();
        return seat < 0 ? Optional.empty()
                : Optional.of(current.getPlayers().get(seat).getId())
                        .filter(bindings::containsKey).map(bindings::get);
    }

    private void lockPreviousOwnerOnHandoff(Optional<String> before) {
        Optional<String> next = expectedHuman();
        if (!before.equals(next) && next.isPresent()) {
            owner = owner.filter(next.orElseThrow()::equals);
        }
    }

    private void startNextHand() {
        if (!hasSignedInSeat()) {
            throw new IllegalStateException("Sign in to deal the next hand.");
        }
        Map<String, Object> previous = publicHistory();
        session.nextHand();
        pastHands.add(previous);
        beginHand();
        bots.resume();
    }

    private void closeTable() {
        session.endTable();
        pastHands.clear();
        review = Optional.empty();
        owner = Optional.empty();
        open = false;
        bots.cancel();
        invalidateSnapshot();
    }

    void stop() {
        stopping = true;
        bots.close();
    }

    private void settleIfEligible() {
        if (!stopping && payment == Payment.IDLE && session.getSettlement().isEmpty()
                && session.getResult().isPresent()) {
            saveSettlement();
        }
    }

    private void saveSettlement() {
        payment = Payment.SAVING;
        invalidateSnapshot();
        try {
            session.settleHand(storage, tableOwner, this::settlementFinished);
        } catch (RejectedExecutionException unavailable) {
            settlementFinished(false);
        } catch (IllegalArgumentException | IllegalStateException | ArithmeticException invalid) {
            payment = Payment.BLOCKED;
            invalidateSnapshot();
        }
    }

    private void settlementFinished(boolean saved) {
        payment = saved ? Payment.IDLE : Payment.FAILED;
        if (saved) {
            revision++;
        }
        invalidateSnapshot();
    }

    private void switchOwner(DesktopRequest request) throws IOException, GeneralSecurityException {
        String account = request.text("accountId");
        if (!binds(account)) {
            throw new IllegalArgumentException("Choose a seated human account.");
        }
        accounts.login(request);
        owner = Optional.of(account);
    }

    private void showdownHandoff(DesktopRequest request) {
        String account = request.text("accountId");
        String player = playerFor(account);
        if (!review.orElseThrow().nextToShow().filter(player::equals).isPresent()) {
            throw new IllegalStateException("Wait for this seat's showdown turn.");
        }
        owner = Optional.of(account);
    }

    private String authorizedPlayer(DesktopRequest request) {
        String account = request.text("accountId");
        requirePrivateOwner(account);
        return playerFor(account);
    }

    private void requirePrivateOwner(String account) {
        if (owner.filter(account::equals).isEmpty()) {
            throw new IllegalArgumentException("Switch to this seat before viewing its hand.");
        }
    }

    private Map<String, Object> inspect(DesktopRequest request) {
        String player = authorizedPlayer(request);
        ReviewedHand hand = review.orElseThrow();
        return Map.of("cards", hand.ownerCards(player), "deferred", hand.showAfterHand(player),
                "validForMillis", accounts.idleLimitMillis(), "engineId", engineId,
                "handId", view().getHandId(), "revision", revision);
    }

    private void disclose(DesktopRequest request) {
        String matchPlayerId = authorizedPlayer(request);
        String choice = request.text("choice");
        switch (choice) {
            case "SHOW":
                session.showCards(matchPlayerId);
                break;
            case "MUCK":
                session.muckCards(matchPlayerId);
                break;
            default:
                throw new IllegalArgumentException("Choose show or muck.");
        }
    }

    private Map<String, Object> histories() {
        List<Map<String, Object>> history = new ArrayList<>(pastHands);
        if (session.getSettlement().isPresent()) {
            history.add(publicHistory());
        }
        return Map.of("hands", history);
    }

    private Map<String, Object> publicHistory() {
        List<Map<String, Object>> seats = new ArrayList<>();
        for (Player player : view().getPlayers()) {
            String id = player.getId();
            String name = Optional.ofNullable(session.getProfileIds().get(id))
                    .map(accounts::displayName)
                    .orElseGet(() -> "Bot " + (player.getSeat() + 1));
            seats.add(Map.of("playerId", id, "name", name, "seat", player.getSeat(),
                    "type", player.getType()));
        }
        return Map.of("number", handNumber, "handId", view().getHandId(),
                "players", seats, "events", review.orElseThrow().events());
    }

    static final class StaleCommand extends IllegalStateException {
        private static final long serialVersionUID = 1L;

        private StaleCommand() {
            super("This table view is out of date.");
        }
    }

    private void requireCurrent(DesktopRequest request) {
        requireHand(request);
        if (revision != request.number("revision")) {
            throw new StaleCommand();
        }
    }

    private void requireHand(DesktopRequest request) {
        requireOpen();
        if (!view().getHandId().equals(request.text("handId"))) {
            throw new StaleCommand();
        }
    }

    private void requireOpen() {
        if (!open) {
            throw new IllegalStateException("Start a table first.");
        }
    }

    private SetupView view() {
        return session.getView().orElseThrow();
    }

    private String playerFor(String accountId) {
        accounts.require(accountId);
        return session.getProfileIds().entrySet().stream()
                .filter(binding -> binding.getValue().equals(accountId)).map(Map.Entry::getKey)
                .findFirst().orElseThrow(() ->
                        new IllegalArgumentException("Choose a human at this table."));
    }

    private String humanActor(DesktopRequest request) {
        String playerId = playerFor(request.text("accountId"));
        SetupView view = view();
        int actor = view.getCurrentActorSeat();
        if (session.getResult().isPresent() || actor < 0
                || !view.getPlayers().get(actor).getId().equals(playerId)) {
            throw new IllegalArgumentException("Only the current human may take this turn.");
        }
        return playerId;
    }

    private Map<String, Object> reveal(DesktopRequest request) {
        session.selectViewer(humanActor(request));
        session.revealCards();
        owner = Optional.of(request.text("accountId"));
        try {
            Map<String, Object> publicState = state();
            List<Map<String, String>> cards = DesktopSnapshot.cards(view().getHoleCards());
            return Map.of("game", publicState, "cards", cards,
                    "validForMillis", accounts.idleLimitMillis());
        } finally {
            session.hideCards();
        }
    }

    private String authorizedActor(DesktopRequest request) {
        String playerId = humanActor(request);
        requirePrivateOwner(request.text("accountId"));
        return playerId;
    }

    private ActionRequest bettingIntent(DesktopRequest request, String id) {
        String action = request.text("action");
        ActionType type = session.getAvailableActions().stream()
                .filter(legal -> legal.name().equals(action)).findFirst().orElseThrow(() ->
                        new IllegalArgumentException("Choose a legal action."));
        return request.has("target")
                ? new ActionRequest(id, type, request.chips("target"))
                : new ActionRequest(id, type);
    }

    private Map<String, Object> wagerQuote(DesktopRequest request) {
        if (!engineId.equals(request.text("engineId"))) {
            throw new StaleCommand();
        }
        DesktopSnapshot snapshot = new DesktopSnapshot(session, accounts);
        long target = request.chips("target");
        return Map.of("handId", view().getHandId(), "revision", revision, "engineId", engineId,
                "quote", snapshot.wagerQuote(target));
    }

    private void botStateChanged() {
        invalidateSnapshot();
        int actions = session.getAcceptedActions().size();
        if (open && actions != reportedActions) {
            reportedActions = actions;
            lockPreviousOwnerOnHandoff(Optional.empty());
            revision++;
            settleIfEligible();
        }
    }

    boolean binds(String accountId) {
        return open && session.getProfileIds().containsValue(accountId);
    }

    void requireRecoverable(String accountId) {
        if (open && !session.canRecoverAccount(accountId)) {
            throw new IllegalStateException("Settle this hand before claiming recovery chips.");
        }
    }

    void credit(String id, long balance) {
        if (binds(id)) {
            session.applyRecoveredBalance(id, balance);
            revision++;
            invalidateSnapshot();
        }
    }
}
