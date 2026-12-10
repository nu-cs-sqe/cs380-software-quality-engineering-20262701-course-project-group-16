package domain.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** Pure contribution-layer settlement; folded chips stay in pots, refunds stay separate. */
public final class PotSettlement {
    private final HandEvaluator evaluator;

    public PotSettlement() { this(new PokerHandEvaluator()); }

    public PotSettlement(HandEvaluator evaluator) {
        this.evaluator = evaluator;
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
        Map<String, Long> payouts = zeroAmounts(state);
        PotLayout layout = PotLayout.from(state);
        Map<String, Long> refunds = layout.getRefunds();
        Map<String, Long> contestedPayouts = zeroAmounts(state);
        List<Map<String, Long>> pots = new ArrayList<>();
        for (PotLayout.Layer layer : layout.getLayers()) {
            List<PlayerState> eligible = eligibleClaimants(claimants, layer);
            Map<String, Long> shares = calculateShares(state, eligible, layer.getAmount());
            boolean countsAsContested = layer.getEligiblePlayers().size() > 1;
            for (Map.Entry<String, Long> award : shares.entrySet()) {
                String playerId = award.getKey();
                long share = award.getValue();
                creditShare(payouts, playerId, share);
                if (countsAsContested) {
                    creditShare(contestedPayouts, playerId, share);
                }
            }
            pots.add(Map.copyOf(shares));
        }
        GameState paidState = completedState(state, payouts, refunds);
        return new Settlement(paidState, payouts, refunds, contestedPayouts, pots);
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

    private static List<PlayerState> eligibleClaimants(List<PlayerState> claimants,
            PotLayout.Layer layer) {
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
        List<PlayerState> winners = winners(state, eligible);
        // Odd chips go clockwise from the seat immediately left of the dealer.
        winners.sort(Comparator.comparingInt(player -> {
            int winnerSeat = player.getPlayer().getSeat();
            int firstPayoutSeat = state.getDealerSeat() + 1;
            int offsetFromFirstPayoutSeat = winnerSeat - firstPayoutSeat;
            return Math.floorMod(offsetFromFirstPayoutSeat, GameConfig.SEAT_COUNT);
        }));
        int winnerCount = winners.size();
        long equalShare = layerChips / winnerCount;
        long oddChipCount = layerChips % winnerCount;
        Map<String, Long> shares = new LinkedHashMap<>();
        for (int index = 0; index < winnerCount; index++) {
            String playerId = winners.get(index).getPlayer().getId();
            long share = equalShare + (index < oddChipCount ? 1 : 0);
            shares.put(playerId, share);
        }
        return shares;
    }

    private List<PlayerState> winners(GameState state, List<PlayerState> eligible) {
        List<PlayerState> winners = new ArrayList<>();
        winners.add(eligible.get(0));
        for (int index = 1; index < eligible.size(); index++) {
            PlayerState candidate = eligible.get(index);
            int comparison = evaluator.compare(holding(state, candidate),
                    holding(state, winners.get(0)));
            if (comparison > 0) {
                winners.clear();
            }
            if (comparison >= 0) {
                winners.add(candidate);
            }
        }
        return winners;
    }

    private static List<Card> holding(GameState state, PlayerState player) {
        List<Card> cards = new ArrayList<>(state.getCommunityCards());
        cards.addAll(player.getHoleCards());
        return cards;
    }

    private static void creditShare(Map<String, Long> totals, String playerId, long share) {
        long updatedTotal = Math.addExact(totals.get(playerId), share);
        totals.put(playerId, updatedTotal);
    }

    private static PlayerStatus paidStatus(PlayerState state, long chips) {
        if (state.getStatus() == PlayerStatus.DEPARTED) {
            return PlayerStatus.DEPARTED;
        }
        return chips == 0 ? PlayerStatus.ELIMINATED : PlayerStatus.ACTIVE;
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
            Player old = state.getPlayer();
            long stackBeforeAward = old.getChipStack();
            long chipsCredited = Math.addExact(
                    payouts.get(old.getId()), refunds.get(old.getId()));
            long chips = Math.addExact(stackBeforeAward, chipsCredited);
            Player paid = new Player(old.getId(), old.getSeat(), old.getType(), chips);
            PlayerStatus status = paidStatus(state, chips);
            players.add(new PlayerState(paid, status,
                    chips == 0 ? List.of() : state.getHoleCards(), 0, 0));
        }
        return players;
    }
}
