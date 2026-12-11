package bot;

import domain.model.Card;
import domain.model.GameConfig;
import domain.model.GameView;
import domain.model.PlayerStatus;
import domain.model.PlayerView;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Immutable legitimate information and a bounded trial count for one equity calculation. */
public final class EquityRequest {
    public static final int MAX_SIMULATIONS = 10000;
    private static final Set<Integer> BETTING_STREET_BOARD_SIZES = Set.of(
            0, GameConfig.FLOP_BOARD_SIZE, GameConfig.TURN_BOARD_SIZE, GameConfig.RIVER_BOARD_SIZE);
    private static final String INVALID_POTS = "Pots require unique IDs and live eligibility.";
    private final String heroId;
    private final List<Card> holeCards;
    private final List<Card> board;
    private final List<String> opponents;
    private final List<EquityPot> pots;
    private final int simulations;
    private final long eligiblePotAmount;
    private final long totalPotAmount;

    public EquityRequest(String heroId, List<Card> holeCards, List<Card> board,
            List<String> opponents, List<EquityPot> pots, int simulations) {
        requireHoldingShape(holeCards, board);
        requireScenarioSize(opponents, pots, simulations);
        requireKnownCards(holeCards, board);
        Set<String> participants = requireParticipants(heroId, opponents);
        requirePots(pots, participants);
        eligiblePotAmount = requireEligibleChips(heroId, pots);
        totalPotAmount = sumPotChips(pots);

        this.heroId = heroId;
        this.holeCards = List.copyOf(holeCards);
        this.board = List.copyOf(board);
        this.opponents = List.copyOf(opponents);
        this.pots = List.copyOf(pots);
        this.simulations = simulations;
    }

    private void requireHoldingShape(List<Card> holes, List<Card> board) {
        if (holes.size() != GameConfig.HOLE_CARDS_PER_PLAYER || !hasBettingStreetBoard(board)) {
            throw new IllegalArgumentException("Use two hole cards and a valid Hold'em board.");
        }
    }

    private boolean hasBettingStreetBoard(List<Card> board) {
        int boardSize = board.size();
        return BETTING_STREET_BOARD_SIZES.contains(boardSize);
    }

    private void requireScenarioSize(List<String> opponents, List<EquityPot> pots,
            int simulations) {
        if (opponents.size() >= GameConfig.SEAT_COUNT || !hasValidPotCount(pots)
                || !hasValidTrialCount(simulations)) {
            throw new IllegalArgumentException("Player, pot or simulation count is out of range.");
        }
    }

    private boolean hasValidPotCount(List<EquityPot> pots) {
        return !pots.isEmpty() && pots.size() <= GameConfig.SEAT_COUNT;
    }

    private boolean hasValidTrialCount(int simulations) {
        return simulations >= 1 && simulations <= MAX_SIMULATIONS;
    }

    private long requireEligibleChips(String heroId, List<EquityPot> pots) {
        long eligibleChips = 0;
        for (EquityPot pot : pots) {
            Set<String> eligiblePlayers = pot.getEligiblePlayers();
            if (eligiblePlayers.contains(heroId)) {
                long potChips = pot.getAmount();
                eligibleChips = Math.addExact(eligibleChips, potChips);
            }
        }
        if (eligibleChips == 0) {
            throw new IllegalArgumentException("The bot must be eligible for an awardable pot.");
        }
        return eligibleChips;
    }

    private long sumPotChips(List<EquityPot> pots) {
        long total = 0;
        for (EquityPot pot : pots) {
            long potChips = pot.getAmount();
            total = Math.addExact(total, potChips);
        }
        return total;
    }

    private void requireKnownCards(List<Card> holes, List<Card> board) {
        Set<Card> known = new HashSet<>();
        addKnown(holes, known);
        addKnown(board, known);
    }

    private void addKnown(List<Card> cards, Set<Card> known) {
        for (Card card : cards) {
            if (!known.add(card)) {
                throw new IllegalArgumentException("Known cards must be unique.");
            }
        }
    }

    private Set<String> requireParticipants(String hero, List<String> opponents) {
        Set<String> players = new HashSet<>();
        addParticipant(players, hero);
        for (String opponent : opponents) {
            addParticipant(players, opponent);
        }
        return players;
    }

    private void addParticipant(Set<String> players, String id) {
        requireId(id);
        if (!players.add(id)) {
            throw new IllegalArgumentException("Participant IDs must be unique.");
        }
    }

    private void requirePots(List<EquityPot> pots, Set<String> players) {
        Set<String> ids = new HashSet<>();
        for (EquityPot pot : pots) {
            String potId = pot.getId();
            if (!ids.add(potId)) {
                throw new IllegalArgumentException(INVALID_POTS);
            }
            Set<String> eligible = pot.getEligiblePlayers();
            if (!players.containsAll(eligible)) {
                throw new IllegalArgumentException(INVALID_POTS);
            }
        }
    }

    private void requireId(String id) {
        if (id.isBlank()) {
            throw new IllegalArgumentException("Participant IDs must be nonblank.");
        }
    }

    /** Uses only the viewer's cards and public information; pots describe a supplied scenario. */
    public static EquityRequest fromView(GameView view, List<EquityPot> pots, int simulations) {
        Optional<PlayerView> viewer = findViewer(view);
        PlayerView hero = viewer.orElseThrow();
        if (!isLive(hero)) {
            throw new IllegalArgumentException("The viewer must still participate in the hand.");
        }
        List<String> opponents = liveOpponentIds(view);
        String heroId = hero.getId();
        List<Card> holeCards = hero.getHoleCards();
        List<Card> board = view.getCommunityCards();
        return new EquityRequest(heroId, holeCards, board, opponents, pots, simulations);
    }

    private static Optional<PlayerView> findViewer(GameView view) {
        String viewerId = view.getViewerId();
        for (PlayerView player : view.getPlayers()) {
            if (player.getId().equals(viewerId)) {
                return Optional.of(player);
            }
        }
        return Optional.empty();
    }

    private static List<String> liveOpponentIds(GameView view) {
        String viewerId = view.getViewerId();
        List<String> opponents = new ArrayList<>();
        for (PlayerView player : view.getPlayers()) {
            if (!isLive(player)) {
                continue;
            }
            String playerId = player.getId();
            if (!playerId.equals(viewerId)) {
                opponents.add(playerId);
            }
        }
        return opponents;
    }

    private static boolean isLive(PlayerView player) {
        PlayerStatus status = player.getStatus();
        return status == PlayerStatus.ACTIVE || status == PlayerStatus.ALL_IN;
    }

    public String getHeroId() { return heroId; }
    public List<Card> getHoleCards() { return holeCards; }
    public List<Card> getBoard() { return board; }
    public List<String> getOpponents() { return opponents; }
    public List<EquityPot> getPots() { return pots; }
    public int getSimulations() { return simulations; }
    public long getEligiblePotAmount() { return eligiblePotAmount; }
    public long getTotalPotAmount() { return totalPotAmount; }
}
