package domain.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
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
        List<PlayerState> seats = state.getPlayerStates();
        Contributions contributions = new Contributions(seats);
        return contributions.layout();
    }

    /** Groups committed chips by level. Only the resulting layout leaves this calculation. */
    private static final class Contributions {
        private final List<PlayerState> players;
        private final List<Layer> layers = new ArrayList<>();
        private final Map<String, Long> refunds = new LinkedHashMap<>();

        private Contributions(List<PlayerState> players) {
            this.players = players;
            for (PlayerState player : players) {
                String playerId = player.getPlayerId();
                refunds.put(playerId, 0L);
            }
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

        private SortedSet<Long> contributionLevels() {
            SortedSet<Long> levels = new TreeSet<>();
            for (PlayerState player : players) {
                long commitment = player.getHandContribution();
                if (commitment > 0) {
                    levels.add(commitment);
                }
            }
            return levels;
        }

        private void addLevel(long level, long chipsPerContributor) {
            List<PlayerState> contributors = contributorsAt(level);
            int contributorCount = contributors.size();
            long layerChips = Math.multiplyExact(chipsPerContributor, contributorCount);
            if (contributorCount == 1) {
                PlayerState soleContributor = contributors.get(0);
                String playerId = soleContributor.getPlayerId();
                refunds.merge(playerId, layerChips, Math::addExact);
                return;
            }
            Set<String> eligibleContributors = eligibleIds(contributors);
            addAwardableLayer(layerChips, eligibleContributors);
        }

        private List<PlayerState> contributorsAt(long level) {
            List<PlayerState> contributors = new ArrayList<>();
            for (PlayerState player : players) {
                long commitment = player.getHandContribution();
                if (commitment >= level) {
                    contributors.add(player);
                }
            }
            return contributors;
        }

        private void addAwardableLayer(long amount, Set<String> eligible) {
            if (continuesLowerPot(eligible)) {
                mergeIntoLowerPot(amount);
                return;
            }
            Set<String> claimants = eligible;
            if (claimants.isEmpty()) {
                claimants = eligibleIds(players);
            }
            if (claimants.isEmpty()) {
                throw new IllegalStateException("A pot requires a remaining player.");
            }
            Layer awardable = new Layer(amount, claimants);
            layers.add(awardable);
        }

        private boolean continuesLowerPot(Set<String> eligible) {
            if (layers.isEmpty()) {
                return false;
            }
            if (eligible.isEmpty()) {
                return true;
            }
            int lowerIndex = layers.size() - 1;
            Layer lower = layers.get(lowerIndex);
            Set<String> lowerClaimants = lower.getEligiblePlayers();
            return lowerClaimants.equals(eligible);
        }

        private void mergeIntoLowerPot(long amount) {
            int lowerIndex = layers.size() - 1;
            Layer lower = layers.get(lowerIndex);
            long lowerChips = lower.getAmount();
            long combinedChips = Math.addExact(lowerChips, amount);
            Layer combined = new Layer(combinedChips, lower.getEligiblePlayers());
            layers.set(lowerIndex, combined);
        }

        private Set<String> eligibleIds(List<PlayerState> seats) {
            return seats.stream().filter(PlayerState::isParticipating)
                    .map(PlayerState::getPlayerId).collect(Collectors.toSet());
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
