package application;

import domain.model.*;
import java.util.*;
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

    void select(GameState hand, String playerId) {
        hide();
        Optional<Player> selected = hand.getPlayers().stream()
                .filter(player -> player.getId().equals(playerId))
                .filter(this::canView)
                .findFirst();
        Player viewer = selected.orElseThrow(() ->
                new IllegalArgumentException("Select a human in this match."));
        seat = viewer.getSeat();
    }

    void followActor(GameState hand) {
        List<Player> players = hand.getPlayers();
        OptionalInt actorSeat = hand.getCurrentActorSeat();
        if (actorSeat.isPresent()) {
            int nextSeat = actorSeat.getAsInt();
            Player actor = players.get(nextSeat);
            if (canView(actor)) {
                giveScreenTo(nextSeat);
                return;
            }
        }
        keepOrReplaceViewer(players);
    }

    private void keepOrReplaceViewer(List<Player> players) {
        Player currentViewer = players.get(seat);
        if (canView(currentViewer)) {
            return;
        }
        Optional<Player> nextViewer = players.stream().filter(this::canView).findFirst();
        nextViewer.ifPresent(viewer -> giveScreenTo(viewer.getSeat()));
    }

    void reveal(GameState hand) {
        List<Player> players = hand.getPlayers();
        Player viewer = players.get(seat);
        if (!canView(viewer)) {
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
        if (player.getType() != PlayerType.HUMAN) {
            return false;
        }
        String playerId = player.getId();
        return !hasDeparted.test(playerId);
    }
}
