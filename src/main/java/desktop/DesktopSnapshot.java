package desktop;

import application.*;
import domain.model.*;
import java.math.BigInteger;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Explicit renderer data projection. Its only card source is the privacy-filtered view. */
final class DesktopSnapshot {
    private static final BigInteger POT_QUARTERS = BigInteger.valueOf(4);
    private static final int HALF_POT_QUARTERS = 2;
    private static final List<String> POT_PRESETS =
            List.of("halfPot", "threeQuarterPot", "fullPot");

    private final SetupSession session;
    private final SetupView view;
    private final DesktopAccounts accounts;
    private final Map<String, String> bindings;

    DesktopSnapshot(SetupSession session, DesktopAccounts accounts) {
        this.session = session;
        this.accounts = accounts;
        view = session.getView().orElseThrow();
        bindings = session.getProfileIds();
    }

    Map<String, Object> render(long revision, long handNumber, boolean hasSignedInSeat) {
        Map<String, Object> game = handFields(revision, handNumber);
        game.put("players", view.getPlayers().stream().map(this::player)
                .collect(Collectors.toList()));
        game.put("capacity", view.getPlayers().size());
        game.put("legal", legal(session.getLegalActions()));
        List<AcceptedAction> actions = session.getAcceptedActions();
        game.put("lastAction", lastAction(actions));
        game.put("streetActions", latestActionsOnStreet(actions));
        game.put("result", session.getResult().<Object>map(this::result).orElse(""));
        game.put("metrics", project(session.getStatistics(), DesktopAccounts::metrics));
        Map<String, TableFunds> funds = session.getTableFunds();
        game.put("funds", project(funds, this::funds));
        Optional<String> blocked = continuationReason(funds, hasSignedInSeat);
        game.put("canNext", session.getSettlement().isPresent() && blocked.isEmpty());
        blocked.ifPresent(reason -> game.put("continuationReason", reason));
        return game;
    }

    private Optional<String> continuationReason(Map<String, TableFunds> funds,
            boolean hasSignedInSeat) {
        if (session.getSettlement().isEmpty()) {
            return Optional.empty();
        }
        if (session.canStartNextHand()) {
            return hasSignedInSeat ? Optional.empty() : Optional.of("signInToDeal");
        }
        List<Player> humans = view.getPlayers().stream()
                .filter(player -> player.getType() == PlayerType.HUMAN)
                .filter(player -> !session.hasDeparted(player.getId()))
                .collect(Collectors.toList());
        if (humans.isEmpty()) {
            return Optional.of("noHumans");
        }
        boolean needsFunding = humans.stream().anyMatch(player -> needsFunding(player, funds));
        return Optional.of(needsFunding ? "fundNextHand" : "cannotNext");
    }

    private boolean needsFunding(Player player, Map<String, TableFunds> funds) {
        String accountId = bindings.get(player.getId());
        if (!funds.containsKey(accountId)) {
            return false;
        }
        TableFunds account = funds.get(accountId);
        return account.needsTopUp() || account.needsRecovery();
    }

    private Map<String, Object> handFields(long revision, long handNumber) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("handId", view.getHandId());
        fields.put("revision", revision);
        fields.put("handNumber", handNumber);
        fields.put("smallBlind", Long.toString(view.getSmallBlind()));
        fields.put("bigBlind", Long.toString(view.getBigBlind()));
        fields.put("phase", view.getPhase());
        fields.put("pot", Long.toString(view.getPot()));
        fields.put("board", cards(view.getCommunityCards()));
        fields.put("actor", session.getResult().isPresent() ? -1 : view.getCurrentActorSeat());
        fields.put("paid", session.getSettlement().isPresent());
        return fields;
    }

    private Map<String, Object> player(Player player) {
        int seat = player.getSeat();
        String id = player.getId();
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("playerId", id);
        fields.put("seat", seat);
        fields.put("name", name(player));
        Optional.ofNullable(bindings.get(id)).ifPresent(accountId ->
                fields.put("accountId", accountId));
        fields.put("type", player.getType());
        fields.put("role", role(seat));
        fields.put("status", session.hasDeparted(id) ? "DEPARTED" : view.getStatuses().get(seat));
        fields.put("stack", Long.toString(player.getChipStack()));
        fields.put("round", Long.toString(view.getRoundContribution(seat)));
        return fields;
    }

    private String name(Player player) {
        return Optional.ofNullable(bindings.get(player.getId()))
                .map(accounts::displayName)
                .orElseGet(() -> "Bot " + (player.getSeat() + 1));
    }

    private Map<String, String> latestActionsOnStreet(List<AcceptedAction> actions) {
        Map<String, String> latest = new LinkedHashMap<>();
        for (AcceptedAction action : actions) {
            if (action.getStreet().name().equals(view.getPhase().name())) {
                latest.put(action.getPlayerId(), action.getType().name());
            }
        }
        return latest;
    }

    private Object lastAction(List<AcceptedAction> actions) {
        if (actions.isEmpty()) {
            return "";
        }
        AcceptedAction action = actions.get(actions.size() - 1);
        Player actor = view.getPlayers().stream()
                .filter(player -> player.getId().equals(action.getPlayerId()))
                .findFirst().orElseThrow();
        return Map.of("playerId", actor.getId(), "name", name(actor), "action", action.getType(),
                "amount", Long.toString(action.getChipsAdded()), "allIn", action.becameAllIn(),
                "target", Long.toString(action.getRoundContributionAfter()));
    }

    private String role(int seat) {
        HandPositions positions = view.getPositions();
        List<String> roles = new ArrayList<>();
        if (seat == positions.getDealerSeat()) {
            roles.add("BTN");
        }
        if (seat == positions.getSmallBlindSeat()) {
            roles.add("SB");
        }
        if (seat == positions.getBigBlindSeat()) {
            roles.add("BB");
        }
        return String.join(",", roles);
    }

    static List<Map<String, String>> cards(List<Card> cards) {
        return cards.stream().map(card -> Map.of("rank", card.getRank().name(),
                "suit", card.getSuit().name())).collect(Collectors.toList());
    }

    private Map<String, Object> legal(LegalActions legal) {
        long call = legal.getCallCost();
        int actor = view.getCurrentActorSeat();
        boolean allInCall = call > 0 && call == view.getPlayers().get(actor).getChipStack();
        Map<String, Object> options = new LinkedHashMap<>();
        options.put("actions", legal.getActions());
        options.put("call", Long.toString(call));
        options.put("allInCall", allInCall);
        Optional<LegalActions.Wager> wager = legal.getWager();
        if (wager.isPresent()) {
            LegalActions.Wager limits = wager.orElseThrow();
            long min = minimum(limits);
            options.put("min", Long.toString(min));
            options.put("max", Long.toString(limits.getMaximumTarget()));
            options.put("minQuote", costOf(min));
            options.put("presets", presets(limits, call));
        } else {
            options.put("min", "0");
            options.put("max", "0");
        }
        return Map.copyOf(options);
    }

    private long minimum(LegalActions.Wager limits) {
        return limits.getShortAllInTarget()
                .orElseGet(() -> limits.getMinimumFullTarget().orElseThrow());
    }

    private List<Map<String, Object>> presets(LegalActions.Wager limits, long call) {
        int actor = view.getCurrentActorSeat();
        long calledTarget = Math.addExact(view.getRoundContribution(actor), call);
        BigInteger potAfterCall = BigInteger.valueOf(Math.addExact(view.getPot(), call));
        BigInteger allIn = BigInteger.valueOf(limits.getMaximumTarget());
        List<Map<String, Object>> choices = new ArrayList<>();
        long previous = 0;
        for (int index = 0; index < POT_PRESETS.size(); index++) {
            int quarters = index + HALF_POT_QUARTERS;
            BigInteger suggested = potFractionTarget(calledTarget, potAfterCall, quarters);
            if (suggested.compareTo(allIn) >= 0) {
                continue;
            }
            long target = suggested.longValueExact();
            if (target != previous && limits.allows(target)) {
                String label = POT_PRESETS.get(index);
                choices.add(preset(label, target));
                previous = target;
            }
        }
        choices.add(preset("ALL_IN", limits.getMaximumTarget()));
        return List.copyOf(choices);
    }

    private BigInteger potFractionTarget(long calledTarget, BigInteger potAfterCall, int quarters) {
        BigInteger scaledPot = potAfterCall.multiply(BigInteger.valueOf(quarters));
        BigInteger raise = scaledPot.divide(POT_QUARTERS);
        return BigInteger.valueOf(calledTarget).add(raise);
    }

    private Map<String, Object> preset(String label, long target) {
        return Map.of("label", label, "target", Long.toString(target), "quote", costOf(target));
    }

    Map<String, String> wagerQuote(long target) {
        session.getLegalActions().getWager().filter(wager -> wager.allows(target))
                .orElseThrow(() -> new IllegalArgumentException("Choose a legal wager."));
        return costOf(target);
    }

    private Map<String, String> costOf(long target) {
        int actor = view.getCurrentActorSeat();
        long cost = Math.subtractExact(target, view.getRoundContribution(actor));
        long remaining = Math.subtractExact(view.getPlayers().get(actor).getChipStack(), cost);
        return Map.of("cost", Long.toString(cost), "remaining", Long.toString(remaining));
    }

    private Map<String, Object> result(ShowdownResult result) {
        Optional<Settlement> paid = session.getSettlement();
        List<String> winners = paid.map(this::paidWinners).orElse(result.getWinnerIds());
        Map<String, String> openingStacks = amounts(session.getOpeningStacks());
        Map<String, String> endingStacks = paid.map(this::finalStacks).orElse(Map.of());
        boolean uncontested = result.isUncontested();
        Map<String, String> payouts = paid.map(Settlement::getPayouts)
                .map(this::amounts).orElse(Map.of());
        List<Map<String, String>> pots = paid.map(this::potShares).orElse(List.of());
        Map<String, String> refunds = paid.map(Settlement::getRefunds)
                .map(this::amounts).orElse(Map.of());
        return Map.of("winners", winners, "uncontested", uncontested,
                "payouts", payouts, "pots", pots, "refunds", refunds,
                "before", openingStacks, "after", endingStacks);
    }

    private List<String> paidWinners(Settlement paid) {
        return paid.getPayouts().entrySet().stream().filter(entry -> entry.getValue() > 0)
                .map(Map.Entry::getKey).collect(Collectors.toList());
    }

    private List<Map<String, String>> potShares(Settlement paid) {
        return paid.getPots().stream().map(this::amounts).collect(Collectors.toList());
    }

    private Map<String, String> finalStacks(Settlement paid) {
        return paid.getState().getPlayers().stream().collect(Collectors.toMap(Player::getId,
                player -> Long.toString(player.getChipStack())));
    }

    private Map<String, String> amounts(Map<String, Long> amounts) {
        return project(amounts, value -> Long.toString(value));
    }

    private Map<String, Object> funds(TableFunds funds) {
        return Map.of("balance", Long.toString(funds.getBalance()),
                "tableChips", Long.toString(funds.getTableChips()),
                "available", Long.toString(funds.getAvailableChips()),
                "net", Long.toString(funds.getSessionNetChange()),
                "min", Long.toString(funds.getMinimumTopUp()),
                "max", Long.toString(funds.getMaximumTopUp()),
                "needsTopUp", funds.needsTopUp(), "needsRecovery", funds.needsRecovery(),
                "canTopUp", funds.getMaximumTopUp() > 0);
    }

    private <T, R> Map<String, R> project(Map<String, T> items, Function<T, R> convert) {
        Map<String, R> result = new LinkedHashMap<>();
        items.forEach((key, item) -> result.put(key, convert.apply(item)));
        return result;
    }
}
