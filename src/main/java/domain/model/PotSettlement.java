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
        List<PlayerState> claimants = showdown.eligibleContenders(state, withdrawn);
        PotLayout layout = PotLayout.from(state);
        return distributeLayers(state, layout, claimants);
    }

    private Settlement distributeLayers(GameState state, PotLayout layout,
            List<PlayerState> claimants) {
        Settlement.Awards awards = new Settlement.Awards(layout);
        for (PotLayout.Layer layer : layout.getLayers()) {
            List<PlayerState> eligible = eligibleClaimants(layer, claimants);
            Map<String, Long> shares = calculateShares(state, eligible, layer.getAmount());
            awards.award(layer, shares);
        }
        return new Settlement(completedState(state, awards), awards);
    }

    private List<PlayerState> eligibleClaimants(PotLayout.Layer layer,
            List<PlayerState> claimants) {
        Set<String> eligibleIds = layer.getEligiblePlayers();
        List<PlayerState> eligible = claimants.stream()
                .filter(player -> eligibleIds.contains(player.getPlayerId()))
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

    private Map<String, Long> splitPot(long layerChips, List<PlayerState> winners) {
        int winnerCount = winners.size();
        long equalShare = layerChips / winnerCount;
        long oddChipCount = layerChips % winnerCount;
        Map<String, Long> shares = new LinkedHashMap<>();
        for (int index = 0; index < winnerCount; index++) {
            String playerId = winners.get(index).getPlayerId();
            long share = equalShare + (index < oddChipCount ? 1 : 0);
            shares.put(playerId, share);
        }
        return Map.copyOf(shares);
    }

    private GameState completedState(GameState before, Settlement.Awards awards) {
        List<PlayerState> players = paidPlayers(before, awards);
        BettingProgress closed = new BettingProgress(0, before.getConfig().getBigBlind(),
                Set.of(), Set.of());
        RoundState complete = new RoundState(GamePhase.COMPLETION, Optional.empty(), closed);
        return before.afterBetting(players, complete, before.getBettingHistory());
    }

    private List<PlayerState> paidPlayers(GameState before, Settlement.Awards awards) {
        List<PlayerState> players = new ArrayList<>();
        for (PlayerState state : before.getPlayerStates()) {
            long creditedChips = awards.chipsFor(state.getPlayerId());
            PlayerState paidPlayer = state.afterSettlement(creditedChips);
            players.add(paidPlayer);
        }
        return players;
    }
}
