package application;

import domain.model.GameConfig;
import domain.model.GameSetup;
import domain.model.GameState;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/** Combines table setup and dealing into the first preflop state of a new match. */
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

    public GameState start(Set<Integer> humanSeats) {
        GameState table = createTable.apply(humanSeats);
        return dealCards.apply(table);
    }
}
