package domain.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Immutable paid-hand result, with contested winnings and refunds kept separate. */
public final class Settlement {
    private final GameState state;
    private final Map<String, Long> payouts;
    private final Map<String, Long> refunds;
    private final Map<String, Long> contestedPayouts;
    private final List<Map<String, Long>> pots;

    Settlement(GameState state, Awards awards) {
        this.state = state;
        payouts = Map.copyOf(awards.payouts);
        refunds = Map.copyOf(awards.refunds);
        contestedPayouts = Map.copyOf(awards.contestedPayouts);
        pots = List.copyOf(awards.pots);
    }

    /** Accumulates individual pot shares and keeps uncalled refunds separate. */
    static final class Awards {
        private final Map<String, Long> refunds;
        private final Map<String, Long> payouts = new LinkedHashMap<>();
        private final Map<String, Long> contestedPayouts = new LinkedHashMap<>();
        private final List<Map<String, Long>> pots = new ArrayList<>();

        Awards(PotLayout layout) {
            refunds = layout.getRefunds();
            for (String playerId : refunds.keySet()) {
                payouts.put(playerId, 0L);
                contestedPayouts.put(playerId, 0L);
            }
        }

        void award(PotLayout.Layer layer, Map<String, Long> shares) {
            pots.add(shares);
            creditShares(payouts, shares);
            // Mucking can change a winner while the original pot remains contested.
            int originalClaimants = layer.getEligiblePlayers().size();
            if (originalClaimants > 1) {
                creditShares(contestedPayouts, shares);
            }
        }

        private void creditShares(Map<String, Long> totals, Map<String, Long> shares) {
            for (Map.Entry<String, Long> award : shares.entrySet()) {
                String playerId = award.getKey();
                long share = award.getValue();
                totals.merge(playerId, share, Math::addExact);
            }
        }

        long chipsFor(String playerId) {
            long payout = payouts.get(playerId);
            long refund = refunds.get(playerId);
            return Math.addExact(payout, refund);
        }
    }

    /** Actual shares by pot, starting with the main pot. Refunds are separate. */
    public List<Map<String, Long>> getPots() { return pots; }

    public GameState getState() { return state; }
    public Map<String, Long> getPayouts() { return payouts; }
    public Map<String, Long> getRefunds() { return refunds; }
    public Map<String, Long> getContestedPayouts() { return contestedPayouts; }
}
