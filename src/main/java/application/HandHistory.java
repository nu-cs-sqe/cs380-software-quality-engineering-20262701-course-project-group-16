package application;

import domain.model.*;
import java.util.*;
import java.util.stream.Collectors;

/** Append-only public facts. A reveal contains exactly the cards made public at that event. */
final class HandHistory {
    private static final int HEADS_UP = 2;
    private static final List<List<String>> POSITIONS_BY_PLAYER_COUNT = List.of(
            List.of("BTN/SB", "BB"),
            List.of("BTN", "SB", "BB"),
            List.of("BTN", "SB", "BB", "CO"),
            List.of("BTN", "SB", "BB", "HJ", "CO"),
            List.of("BTN", "SB", "BB", "UTG", "HJ", "CO"));

    private final List<Map<String, Object>> events = new ArrayList<>();
    private GamePhase street = GamePhase.PREFLOP;
    private int boardSize;

    HandHistory(GameState opening, Map<String, Long> openingStacks) {
        recordOpening(opening, openingStacks);
        List<PlayerState> seats = opening.getPlayerStates();
        PlayerState smallBlind = seats.get(opening.getSmallBlindSeat());
        blind(smallBlind, "SMALL_BLIND");
        PlayerState bigBlind = seats.get(opening.getBigBlindSeat());
        blind(bigBlind, "BIG_BLIND");
    }

    private void recordOpening(GameState opening, Map<String, Long> openingStacks) {
        Map<String, String> stacks = amounts(openingStacks);
        List<String> dealt = opening.getPlayerStates().stream()
                .filter(PlayerState::isDealtSeat)
                .map(PlayerState::getPlayer)
                .map(Player::getId)
                .collect(Collectors.toUnmodifiableList());
        int dealerSeat = opening.getDealerSeat();
        Map<String, String> positions = positionLabels(opening);
        append("OPEN", Map.of("stacks", stacks, "dealer", dealerSeat,
                "dealt", dealt, "positions", positions));
    }

    private Map<String, String> positionLabels(GameState opening) {
        int dealer = opening.getDealerSeat();
        List<PlayerState> occupied = opening.getPlayerStates().stream()
                .filter(PlayerState::isDealtSeat)
                .sorted(Comparator.comparingInt(seat -> distanceFromDealer(seat, dealer)))
                .collect(Collectors.toList());
        if (occupied.size() < HEADS_UP) {
            return Map.of();
        }
        int labelSetIndex = occupied.size() - HEADS_UP;
        List<String> labels = POSITIONS_BY_PLAYER_COUNT.get(labelSetIndex);
        Map<String, String> positions = new LinkedHashMap<>();
        for (int index = 0; index < occupied.size(); index++) {
            PlayerState seat = occupied.get(index);
            Player player = seat.getPlayer();
            String position = labels.get(index);
            positions.put(player.getId(), position);
        }
        return Map.copyOf(positions);
    }

    private int distanceFromDealer(PlayerState state, int dealer) {
        Player player = state.getPlayer();
        int seatOffset = player.getSeat() - dealer;
        return Math.floorMod(seatOffset, GameConfig.SEAT_COUNT);
    }

    private void blind(PlayerState seat, String kind) {
        Player player = seat.getPlayer();
        String playerId = player.getId();
        String postedChips = Long.toString(seat.getHandContribution());
        boolean isAllIn = player.getChipStack() == 0;
        append(kind, Map.of("playerId", playerId, "amount", postedChips, "allIn", isAllIn));
    }

    void action(AcceptedAction action) {
        String kind = action.getType().name();
        String playerId = action.getPlayerId();
        String roundContribution = Long.toString(action.getRoundContributionAfter());
        String chipsAdded = Long.toString(action.getChipsAdded());
        boolean becameAllIn = action.becameAllIn();
        append(kind, Map.of("playerId", playerId, "target", roundContribution,
                "amount", chipsAdded, "allIn", becameAllIn));
    }

    void deal(List<Card> dealt) {
        if (opensStreet(dealt, GameConfig.FLOP_BOARD_SIZE)) {
            boardStreet(GamePhase.FLOP, dealt, GameConfig.FLOP_BOARD_SIZE);
        }
        if (opensStreet(dealt, GameConfig.TURN_BOARD_SIZE)) {
            boardStreet(GamePhase.TURN, dealt, GameConfig.TURN_BOARD_SIZE);
        }
        if (opensStreet(dealt, GameConfig.RIVER_BOARD_SIZE)) {
            boardStreet(GamePhase.RIVER, dealt, GameConfig.RIVER_BOARD_SIZE);
        }
    }

    private boolean opensStreet(List<Card> dealt, int streetBoardSize) {
        return boardSize < streetBoardSize && dealt.size() >= streetBoardSize;
    }

    private void boardStreet(GamePhase next, List<Card> dealt, int size) {
        street = next;
        boardSize = size;
        List<Card> cardsOnStreet = dealt.subList(0, size);
        List<Card> publicBoard = List.copyOf(cardsOnStreet);
        append("DEAL", Map.of("board", publicBoard));
    }

    void showdown() {
        street = GamePhase.SHOWDOWN;
        append("SHOWDOWN", Map.of());
    }

    void muck(String id) {
        append("MUCKED", Map.of("playerId", id));
    }

    void show(String id, String kind, List<Card> cards, Optional<String> category) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("playerId", id);
        fields.put("cards", cards);
        category.ifPresent(name -> fields.put("category", name));
        append(kind, fields);
    }

    void award(Settlement paid, Map<String, String> categories) {
        Map<String, String> payouts = amounts(paid.getPayouts());
        Map<String, String> refunds = amounts(paid.getRefunds());
        List<Map<String, String>> potDistributions = paid.getPots().stream()
                .map(this::amounts)
                .collect(Collectors.toUnmodifiableList());

        append("AWARD", Map.of("payouts", payouts, "refunds", refunds,
                "categories", categories, "pots", potDistributions));
    }

    private Map<String, String> amounts(Map<String, Long> values) {
        Map<String, String> chips = new LinkedHashMap<>();
        values.forEach((playerId, amount) -> {
            String exactAmount = Long.toString(amount);
            chips.put(playerId, exactAmount);
        });
        return Map.copyOf(chips);
    }

    private void append(String kind, Map<String, Object> fields) {
        Map<String, Object> event = new LinkedHashMap<>(fields);
        event.put("kind", kind);
        event.put("street", street);
        Map<String, Object> recorded = Map.copyOf(event);
        events.add(recorded);
    }

    List<Map<String, Object>> events() { return List.copyOf(events); }
}
