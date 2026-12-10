package domain.model;

/** Furthest point a player reached in a completed hand, for player statistics. */
public enum HandParticipation {
    NO_FLOP,
    FLOP_WITHOUT_SHOWDOWN,
    SHOWDOWN;

    boolean sawFlop() {
        return this != NO_FLOP;
    }
}
