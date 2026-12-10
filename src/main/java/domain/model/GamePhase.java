package domain.model;

import java.util.Optional;
import java.util.Set;

public enum GamePhase {
    SETUP(0),
    PREFLOP(BettingStreet.PREFLOP, 0),
    FLOP(BettingStreet.FLOP, GameConfig.FLOP_BOARD_SIZE),
    TURN(BettingStreet.TURN, GameConfig.TURN_BOARD_SIZE),
    RIVER(BettingStreet.RIVER, GameConfig.RIVER_BOARD_SIZE),
    SHOWDOWN(GameConfig.RIVER_BOARD_SIZE),
    COMPLETION(0, GameConfig.FLOP_BOARD_SIZE, GameConfig.TURN_BOARD_SIZE,
            GameConfig.RIVER_BOARD_SIZE);

    private final Optional<BettingStreet> street;
    private final Set<Integer> boardSizes;

    GamePhase(BettingStreet street, int boardSize) {
        this.street = Optional.of(street);
        this.boardSizes = Set.of(boardSize);
    }

    GamePhase(Integer... boardSizes) {
        this.street = Optional.empty();
        this.boardSizes = Set.of(boardSizes);
    }

    boolean acceptsBoardSize(int size) {
        return boardSizes.contains(size);
    }

    Optional<BettingStreet> bettingStreet() {
        return street;
    }

    GamePhase nextStreet() {
        switch (this) {
            case PREFLOP:
                return FLOP;
            case FLOP:
                return TURN;
            case TURN:
                return RIVER;
            case RIVER:
                return SHOWDOWN;
            default:
                throw new UnsupportedOperationException("Only a betting street has a next street.");
        }
    }
}
