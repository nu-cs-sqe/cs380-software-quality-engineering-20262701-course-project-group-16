package domain.model;

public enum Rank {
    TWO, THREE, FOUR, FIVE, SIX, SEVEN, EIGHT, NINE, TEN,
    JACK, QUEEN, KING, ACE;

    private static final int DEUCE_VALUE = 2;

    int highCardValue() {
        return ordinal() + DEUCE_VALUE;
    }
}
