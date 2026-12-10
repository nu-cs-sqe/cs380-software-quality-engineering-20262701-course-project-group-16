package application;

import domain.model.GameState;
import domain.model.Player;
import domain.model.PlayerType;
import java.util.List;
import java.util.OptionalInt;
import java.util.function.Predicate;

/** Tracks who holds the shared screen and whether that player has revealed their cards. */
final class PrivateCardHandoff {
    private final Predicate<String> hasDeparted;
    private int seat;
    private boolean revealed;

    PrivateCardHandoff(Predicate<String> hasDeparted) {
        this.hasDeparted = hasDeparted;
    }

    void beginHand() {
        seat = 0;
        hide();
    }

    void select(GameState hand, String id) {
        hide();
        Player viewer = hand.getPlayers().stream()
                .filter(player -> player.getId().equals(id) && canView(player))
                .findFirst().orElseThrow(() ->
                        new IllegalArgumentException("Select a human in this match."));
        seat = viewer.getSeat();
    }

    void followActor(GameState hand) {
        List<Player> players = hand.getPlayers();
        OptionalInt actor = hand.getCurrentActorSeat();
        if (actor.isPresent() && canView(players.get(actor.getAsInt()))) {
            giveScreenTo(actor.getAsInt());
        } else if (!canView(players.get(seat))) {
            players.stream().filter(this::canView).findFirst()
                    .ifPresent(player -> giveScreenTo(player.getSeat()));
        }
    }

    void reveal(GameState hand) {
        if (!canView(hand.getPlayers().get(seat))) {
            throw new IllegalStateException("Select a remaining human player.");
        }
        revealed = true;
    }

    void hide() {
        revealed = false;
    }

    SetupView view(GameState state) {
        return new SetupView(state, seat, revealed);
    }

    private void giveScreenTo(int nextSeat) {
        if (seat != nextSeat) {
            hide();
            seat = nextSeat;
        }
    }

    private boolean canView(Player player) {
        return player.getType() == PlayerType.HUMAN && !hasDeparted.test(player.getId());
    }
}
