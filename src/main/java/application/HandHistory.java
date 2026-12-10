package application;

import domain.model.AcceptedAction;
import domain.model.Card;
import domain.model.GameConfig;
import domain.model.GamePhase;
import domain.model.GameState;
import domain.model.PlayerState;
import domain.model.Settlement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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

    HandHistory(GameState opening) {
        recordOpening(opening);
        blind(opening.getPlayerStates().get(opening.getSmallBlindSeat()), "SMALL_BLIND");
        blind(opening.getPlayerStates().get(opening.getBigBlindSeat()), "BIG_BLIND");
    }

    private void recordOpening(GameState opening) {
        Map<String, String> stacks = new LinkedHashMap<>();
        List<String> dealt = new ArrayList<>();
        for (PlayerState seat : opening.getPlayerStates()) {
            long chips = Math.addExact(seat.getPlayer().getChipStack(), seat.getHandContribution());
            stacks.put(seat.getPlayer().getId(), Long.toString(chips));
            if (seat.isDealtSeat()) {
                dealt.add(seat.getPlayer().getId());
            }
        }
        append("OPEN", Map.of("stacks", Map.copyOf(stacks), "dealer", opening.getDealerSeat(),
                "dealt", List.copyOf(dealt), "positions", positionLabels(opening)));
    }

    private static Map<String, String> positionLabels(GameState opening) {
        int dealer = opening.getDealerSeat();
        List<PlayerState> occupied = opening.getPlayerStates().stream()
                .filter(PlayerState::isDealtSeat)
                .sorted(Comparator.comparingInt(seat -> distanceFromDealer(seat, dealer)))
                .collect(Collectors.toList());
        if (occupied.size() < HEADS_UP) {
            return Map.of();
        }
        List<String> labels = POSITIONS_BY_PLAYER_COUNT.get(occupied.size() - HEADS_UP);
        Map<String, String> positions = new LinkedHashMap<>();
        for (int index = 0; index < occupied.size(); index++) {
            String id = occupied.get(index).getPlayer().getId();
            positions.put(id, labels.get(index));
        }
        return Map.copyOf(positions);
    }

    private static int distanceFromDealer(PlayerState player, int dealer) {
        int seat = player.getPlayer().getSeat();
        return Math.floorMod(seat - dealer, GameConfig.SEAT_COUNT);
    }

    private void blind(PlayerState seat, String kind) {
        append(kind, Map.of("playerId", seat.getPlayer().getId(),
                "amount", Long.toString(seat.getHandContribution()),
                "allIn", seat.getPlayer().getChipStack() == 0));
    }

    void action(AcceptedAction action) {
        append(action.getType().name(), Map.of("playerId", action.getPlayerId(),
                "target", Long.toString(action.getRoundContributionAfter()),
                "amount", Long.toString(action.getChipsAdded()), "allIn", action.becameAllIn()));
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
        List<Card> publicBoard = List.copyOf(dealt.subList(0, size));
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
                .map(HandHistory::amounts)
                .collect(Collectors.toUnmodifiableList());

        append("AWARD", Map.of("payouts", payouts, "refunds", refunds,
                "categories", categories, "pots", potDistributions));
    }

    private static Map<String, String> amounts(Map<String, Long> values) {
        Map<String, String> chips = new LinkedHashMap<>();
        values.forEach((id, amount) -> chips.put(id, Long.toString(amount)));
        return Map.copyOf(chips);
    }

    private void append(String kind, Map<String, Object> fields) {
        Map<String, Object> event = new LinkedHashMap<>(fields);
        event.put("kind", kind);
        event.put("street", street);
        events.add(Map.copyOf(event));
    }

    List<Map<String, Object>> events() { return List.copyOf(events); }
}
