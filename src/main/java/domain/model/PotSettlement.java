package domain.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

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
            long layerChips = layer.getAmount();
            Map<String, Long> shares = calculateShares(state, eligible, layerChips);
            awards.award(layer, shares);
        }
        GameState paid = completedState(state, awards);
        return new Settlement(paid, awards);
    }

    private List<PlayerState> eligibleClaimants(PotLayout.Layer layer,
            List<PlayerState> claimants) {
        Set<String> eligibleIds = layer.getEligiblePlayers();
        List<PlayerState> eligible = new ArrayList<>();
        for (PlayerState claimant : claimants) {
            String claimantId = claimant.getPlayerId();
            if (eligibleIds.contains(claimantId)) {
                eligible.add(claimant);
            }
        }
        if (eligible.isEmpty()) {
            throw new IllegalStateException("A pot must have a remaining claimant.");
        }
        return eligible;
    }

    private Map<String, Long> calculateShares(GameState state, List<PlayerState> eligible,
            long layerChips) {
        List<PlayerState> winners = showdown.winners(state, eligible);
        int dealerSeat = state.getDealerSeat();
        Comparator<PlayerState> oddChipOrder = Comparator.comparingInt(winner -> {
            Player player = winner.getPlayer();
            return SeatOrder.clockwiseOffsetAfter(dealerSeat, player.getSeat());
        });
        winners.sort(oddChipOrder);
        return splitPot(layerChips, winners);
    }

    private Map<String, Long> splitPot(long layerChips, List<PlayerState> winners) {
        int winnerCount = winners.size();
        long equalShare = layerChips / winnerCount;
        long oddChipCount = layerChips % winnerCount;
        Map<String, Long> shares = new LinkedHashMap<>();
        for (int index = 0; index < winnerCount; index++) {
            PlayerState winner = winners.get(index);
            String playerId = winner.getPlayerId();
            int oddChip = index < oddChipCount ? 1 : 0;
            long share = equalShare + oddChip;
            shares.put(playerId, share);
        }
        return Map.copyOf(shares);
    }

    private GameState completedState(GameState before, Settlement.Awards awards) {
        List<PlayerState> players = paidPlayers(before, awards);
        GameConfig config = before.getConfig();
        long bigBlind = config.getBigBlind();
        BettingProgress closed = new BettingProgress(0, bigBlind, Set.of(), Set.of());
        RoundState complete = new RoundState(GamePhase.COMPLETION, Optional.empty(), closed);
        BettingHistory history = before.getBettingHistory();
        return before.afterBetting(players, complete, history);
    }

    private List<PlayerState> paidPlayers(GameState before, Settlement.Awards awards) {
        List<PlayerState> players = new ArrayList<>();
        for (PlayerState state : before.getPlayerStates()) {
            String playerId = state.getPlayerId();
            long creditedChips = awards.chipsFor(playerId);
            PlayerState paidPlayer = state.afterSettlement(creditedChips);
            players.add(paidPlayer);
        }
        return players;
    }
}
