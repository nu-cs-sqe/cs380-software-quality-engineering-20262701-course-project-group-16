package bot;

import java.util.LinkedHashMap;
import java.util.Map;

/** Immutable estimate values for application-port unit tests; no simulation is run. */
public final class BotEstimateValues {
    private BotEstimateValues() { }

    public static EquityEstimate fixed(EquityRequest request, double equity) {
        Map<String, Double> shares = new LinkedHashMap<>();
        for (EquityPot pot : request.getPots()) {
            String potId = pot.getId();
            boolean canWinPot = pot.getEligiblePlayers().contains(request.getHeroId());
            shares.put(potId, canWinPot ? equity : 0);
        }
        int trials = request.getSimulations();
        double expectedPayout = request.getEligiblePotAmount() * equity;
        return new EquityEstimate(trials, shares, equity, expectedPayout);
    }
}
