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
        return distributeLayers(state, PotLayout.from(state), claimants);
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
        Map<String, Long> contested = zeroAmounts(state);
        List<Map<String, Long>> pots = new ArrayList<>();
        for (PotLayout.Layer layer : layout.getLayers()) {
            List<PlayerState> eligible = eligibleClaimants(layer, claimants);
            Map<String, Long> shares = payLayer(state, eligible, layer.getAmount());
            pots.add(shares);
            shares.forEach((id, share) -> payouts.merge(id, share, Math::addExact));
            // A showdown muck can change who wins while the original pot remains contested.
            if (layer.getEligiblePlayers().size() > 1) {
                shares.forEach((id, share) -> contested.merge(id, share, Math::addExact));
            }
        }
        Map<String, Long> refunds = layout.getRefunds();
        return new Settlement(completedState(state, payouts, refunds), payouts, refunds,
                contested, pots);
    }

    private static List<PlayerState> eligibleClaimants(PotLayout.Layer layer,
            List<PlayerState> claimants) {
        List<PlayerState> eligible = claimants.stream()
                .filter(player -> layer.getEligiblePlayers().contains(player.getPlayer().getId()))
                .collect(Collectors.toList());
        if (eligible.isEmpty()) {
            throw new IllegalStateException("A pot must have a remaining claimant.");
        }
        return eligible;
    }

    private Map<String, Long> payLayer(GameState state, List<PlayerState> eligible, long amount) {
        Map<String, Long> shares = new LinkedHashMap<>();
        List<PlayerState> winners = showdown.winners(state, eligible);
        int dealerSeat = state.getDealerSeat();
        winners.sort(Comparator.comparingInt(player ->
                SeatOrder.clockwiseOffsetAfter(dealerSeat, player.getPlayer().getSeat())));
        int winnerCount = winners.size();
        long equalShare = amount / winnerCount;
        long oddChipCount = amount % winnerCount;
        for (int index = 0; index < winners.size(); index++) {
            PlayerState winner = winners.get(index);
            long share = equalShare + (index < oddChipCount ? 1 : 0);
            shares.put(winner.getPlayer().getId(), share);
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
