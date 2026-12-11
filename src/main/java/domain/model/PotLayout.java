package domain.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Public contribution layers and refunds; retains no cards, deck or game snapshot. */
public final class PotLayout {
    private final List<Layer> layers;
    private final Map<String, Long> refunds;

    private PotLayout(List<Layer> layers, Map<String, Long> refunds) {
        this.layers = List.copyOf(layers);
        this.refunds = Map.copyOf(refunds);
    }

    public static PotLayout from(GameState state) {
        return new Contributions(state.getPlayerStates()).layout();
    }

    /** Groups committed chips by level. Only the resulting layout leaves this calculation. */
    private static final class Contributions {
        private final List<PlayerState> players;
        private final List<Layer> layers = new ArrayList<>();
        private final Map<String, Long> refunds = new LinkedHashMap<>();

        private Contributions(List<PlayerState> players) {
            this.players = players;
            players.forEach(player -> refunds.put(player.getPlayer().getId(), 0L));
        }

        private PotLayout layout() {
            long previousLevel = 0;
            for (long level : contributionLevels()) {
                long chipsPerContributor = level - previousLevel;
                addLevel(level, chipsPerContributor);
                previousLevel = level;
            }
            return new PotLayout(layers, refunds);
        }

        private List<Long> contributionLevels() {
            return players.stream()
                    .map(PlayerState::getHandContribution)
                    .filter(amount -> amount > 0)
                    .distinct()
                    .sorted()
                    .collect(Collectors.toList());
        }

        private void addLevel(long level, long chipsPerContributor) {
            List<PlayerState> contributors = players.stream()
                    .filter(player -> player.getHandContribution() >= level)
                    .collect(Collectors.toList());
            int contributorCount = contributors.size();
            long layerChips = Math.multiplyExact(chipsPerContributor, contributorCount);
            if (contributorCount == 1) {
                String playerId = contributors.get(0).getPlayer().getId();
                refunds.merge(playerId, layerChips, Math::addExact);
                return;
            }
            addAwardableLayer(layerChips, eligibleIds(contributors));
        }

        private void addAwardableLayer(long amount, Set<String> eligible) {
            if (continuesLowerPot(eligible)) {
                mergeIntoLowerPot(amount);
                return;
            }
            Set<String> claimants = eligible.isEmpty() ? eligibleIds(players) : eligible;
            if (claimants.isEmpty()) {
                throw new IllegalStateException("A pot requires a remaining player.");
            }
            layers.add(new Layer(amount, claimants));
        }

        private boolean continuesLowerPot(Set<String> eligible) {
            if (layers.isEmpty()) {
                return false;
            }
            Layer lower = layers.get(layers.size() - 1);
            return eligible.isEmpty() || lower.getEligiblePlayers().equals(eligible);
        }

        private void mergeIntoLowerPot(long amount) {
            int lowerIndex = layers.size() - 1;
            Layer lower = layers.get(lowerIndex);
            long combinedChips = Math.addExact(lower.getAmount(), amount);
            Layer combined = new Layer(combinedChips, lower.getEligiblePlayers());
            layers.set(lowerIndex, combined);
        }

        private Set<String> eligibleIds(List<PlayerState> seats) {
            return seats.stream().filter(PlayerState::isParticipating)
                    .map(player -> player.getPlayer().getId()).collect(Collectors.toSet());
        }
    }

    public List<Layer> getLayers() { return layers; }
    public Map<String, Long> getRefunds() { return refunds; }

    /** Awardable pot slice; a unique-contributor layer is represented only as a refund. */
    public static final class Layer {
        private final long amount;
        private final Set<String> eligible;

        private Layer(long amount, Set<String> eligible) {
            this.amount = amount;
            this.eligible = Set.copyOf(eligible);
        }

        public long getAmount() { return amount; }
        public Set<String> getEligiblePlayers() { return eligible; }
    }
}
