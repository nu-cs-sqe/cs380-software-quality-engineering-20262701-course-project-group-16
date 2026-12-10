package application;

import domain.model.GameConfig;
import domain.model.GameSetup;
import domain.model.GameState;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/** Supplies the seat setup and card dealer for a funded session. */
public final class GameInitializer {
    private final Function<Set<Integer>, GameState> createTable;
    private final UnaryOperator<GameState> dealCards;

    /** Uses the default match settings and normal random sources. */
    public GameInitializer() {
        this(new GameConfig(), new Random(), new Random());
    }

    /**
     * Uses separate random sources for dealer selection and deck shuffling.
     */
    public GameInitializer(GameConfig config, Random dealerRandom, Random deckRandom) {
        this.createTable = new GameSetup(config, dealerRandom)::create;
        this.dealCards = new InitialDeal(deckRandom)::deal;
    }

    // Package composition boundary: setup owns validation; dealing owns cards and snapshots.
    GameInitializer(Function<Set<Integer>, GameState> createTable,
            UnaryOperator<GameState> dealCards) {
        this.createTable = createTable;
        this.dealCards = dealCards;
    }

    GameState prepareTable(Set<Integer> humanSeats) {
        return createTable.apply(humanSeats);
    }

    GameState deal(GameState fundedTable) {
        return dealCards.apply(fundedTable);
    }
}
