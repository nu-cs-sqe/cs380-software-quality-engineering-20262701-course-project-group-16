package domain.model;

/** Identity, rules and seats of the button and blinds for the duration of one hand. */
public final class HandContext {
    private final GameConfig config;
    private final String handId;
    private final HandPositions positions;

    public HandContext(GameConfig config, String handId, HandPositions positions) {
        this.config = config;
        this.handId = handId;
        this.positions = positions;
        if (handId.isBlank()) {
            throw new IllegalArgumentException("Hand identity must not be blank.");
        }
    }

    GameConfig config() { return config; }

    String handId() { return handId; }

    HandPositions positions() { return positions; }
}
