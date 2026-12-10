package domain.model;

/** ELIMINATED applies between hands; a zero-stack live participant is ALL_IN. */
public enum PlayerStatus {
    ACTIVE,
    FOLDED,
    ALL_IN,
    ELIMINATED,
    DEPARTED
}
