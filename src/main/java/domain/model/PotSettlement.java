package domain.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** Settles main and side pots. Folded chips stay in the pot, and uncalled bets are refunded. */
public final class PotSettlement {
    private final ShowdownResolver showdown;

    public PotSettlement() {
        this(new PokerHandEvaluator());
    }

    public PotSettlement(HandEvaluator evaluator) {
        this.showdown = new ShowdownResolver(evaluator);
    }

    /**
     * Pays a decision-free showdown or uncontested hand, returning a completed snapshot.
     * Tied pots give odd chips clockwise after the dealer. The input is never modified.
     * @throws IllegalStateException unless the hand is ready and all pots have eligible winners
     */
    public Settlement settle(GameState state) {
        return settle(state, Set.of());
    }

    /** Awards each pot to live claimants. A showdown muck leaves all committed chips in place. */
    public Settlement settle(GameState state, Set<String> withdrawn) {
        requireReady(state);
        List<PlayerState> claimants = ShowdownResolver.eligibleContenders(state, withdrawn);
        PotLayout layout = PotLayout.from(state);
        return distributeLayers(state, layout, claimants);
    }

    private static void requireReady(GameState state) {
        long live = state.getPlayerStates().stream().filter(PlayerState::isParticipating).count();
        if (state.getPhase() == GamePhase.SETUP || state.getPhase() == GamePhase.COMPLETION
                || state.getCurrentActorId().isPresent()
                || !state.getBettingProgress().getPlayersAllowedToRaise().isEmpty()
                || live == 0 || (live > 1 && state.getPhase() != GamePhase.SHOWDOWN)) {
            throw new IllegalStateException("Finish the betting decisions before settling.");
        }
    }

    private static Map<String, Long> zeroAmounts(GameState state) {
        Map<String, Long> amounts = new LinkedHashMap<>();
        for (Player player : state.getPlayers()) {
            amounts.put(player.getId(), 0L);
        }
        return amounts;
    }

    private Settlement distributeLayers(GameState state, PotLayout layout,
            List<PlayerState> claimants) {
        Map<String, Long> payouts = zeroAmounts(state);
        Map<String, Long> contestedPayouts = zeroAmounts(state);
        List<Map<String, Long>> pots = new ArrayList<>();
        for (PotLayout.Layer layer : layout.getLayers()) {
            List<PlayerState> eligible = eligibleClaimants(layer, claimants);
            Map<String, Long> shares = calculateShares(state, eligible, layer.getAmount());
            pots.add(shares);
            creditShares(payouts, shares);
            // A showdown muck can change who wins while the original pot remains contested.
            if (layer.getEligiblePlayers().size() > 1) {
                creditShares(contestedPayouts, shares);
            }
        }
        Map<String, Long> refunds = layout.getRefunds();
        GameState paidState = completedState(state, payouts, refunds);
        return new Settlement(paidState, payouts, refunds, contestedPayouts, pots);
    }

    private static void creditShares(Map<String, Long> totals, Map<String, Long> shares) {
        shares.forEach((id, share) -> totals.merge(id, share, Math::addExact));
    }

    private static List<PlayerState> eligibleClaimants(PotLayout.Layer layer,
            List<PlayerState> claimants) {
        Set<String> eligibleIds = layer.getEligiblePlayers();
        List<PlayerState> eligible = claimants.stream()
                .filter(player -> eligibleIds.contains(player.getPlayer().getId()))
                .collect(Collectors.toList());
        if (eligible.isEmpty()) {
            throw new IllegalStateException("A pot must have a remaining claimant.");
        }
        return eligible;
    }

    private Map<String, Long> calculateShares(GameState state, List<PlayerState> eligible,
            long layerChips) {
        List<PlayerState> winners = showdown.winners(state, eligible);
        int dealerSeat = state.getDealerSeat();
        winners.sort(Comparator.comparingInt(player ->
                SeatOrder.clockwiseOffsetAfter(dealerSeat, player.getPlayer().getSeat())));
        return splitPot(layerChips, winners);
    }

    private static Map<String, Long> splitPot(long layerChips, List<PlayerState> winners) {
        int winnerCount = winners.size();
        long equalShare = layerChips / winnerCount;
        long oddChipCount = layerChips % winnerCount;
        Map<String, Long> shares = new LinkedHashMap<>();
        for (int index = 0; index < winnerCount; index++) {
            String playerId = winners.get(index).getPlayer().getId();
            long share = equalShare + (index < oddChipCount ? 1 : 0);
            shares.put(playerId, share);
        }
        return Map.copyOf(shares);
    }

    private static GameState completedState(GameState before, Map<String, Long> payouts,
            Map<String, Long> refunds) {
        List<PlayerState> players = paidPlayers(before, payouts, refunds);
        return GameState.create(before.getConfig(), before.getHandId(), GamePhase.COMPLETION,
                players, before.getPositions(), Optional.empty(), before.getCommunityCards(),
                before.getRemainingDeck(), new BettingProgress(0, before.getConfig().getBigBlind(),
                Set.of(), Set.of()), before.getBettingHistory());
    }

    private static List<PlayerState> paidPlayers(GameState before, Map<String, Long> payouts,
            Map<String, Long> refunds) {
        List<PlayerState> players = new ArrayList<>();
        for (PlayerState state : before.getPlayerStates()) {
            String id = state.getPlayer().getId();
            long credited = Math.addExact(payouts.get(id), refunds.get(id));
            players.add(state.afterSettlement(credited));
        }
        return players;
    }
}
