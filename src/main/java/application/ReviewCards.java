package application;

import application.ReviewedHand.Visibility;
import domain.model.Card;
import domain.model.PlayerState;
import domain.model.PlayerType;
import domain.model.PokerHandEvaluator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Tracks private holdings and records each change to the publicly visible cards. */
final class ReviewCards {
    private final Map<String, List<Card>> pockets = new LinkedHashMap<>();
    private final Map<String, Visibility> visibility = new LinkedHashMap<>();
    private final Set<String> bots = new HashSet<>();
    private final Set<String> winners = new HashSet<>();
    private final PokerHandEvaluator evaluator = new PokerHandEvaluator();
    private final HandHistory history;
    private List<Card> board = List.of();
    private Map<String, Object> runout = Map.of();

    ReviewCards(List<PlayerState> seats, HandHistory history) {
        this.history = history;
        registerDealtSeats(seats);
    }

    private void registerDealtSeats(List<PlayerState> seats) {
        for (PlayerState seat : seats) {
            String id = seat.getPlayer().getId();
            if (seat.isDealtSeat()) {
                pockets.put(id, seat.getHoleCards());
                visibility.put(id, Visibility.HIDDEN);
            }
            if (seat.getPlayer().getType() == PlayerType.BOT) {
                bots.add(id);
            }
        }
    }

    void deal(List<Card> dealt) {
        board = dealt;
        history.deal(board);
    }

    void exposeForRunout(List<PlayerState> live, int finalBoardSize) {
        for (PlayerState seat : live) {
            table(seat.getPlayer().getId());
        }
        if (board.size() < finalBoardSize) {
            runout = Map.of("from", board.size(), "shown", shown());
        }
    }

    Map<String, Object> runout() { return runout; }

    boolean isBot(String id) { return bots.contains(id); }

    Map<String, Visibility> visibility() { return Map.copyOf(visibility); }

    Map<String, List<Card>> shown() {
        Map<String, List<Card>> publicCards = new LinkedHashMap<>();
        visibility.forEach((id, state) -> {
            if (state == Visibility.VOLUNTARILY_SHOWN || state == Visibility.SHOWDOWN_REVEALED) {
                publicCards.put(id, pockets.get(id));
            }
        });
        return Map.copyOf(publicCards);
    }

    List<Card> ownerCards(String id) {
        requireDealtHuman(id);
        return pockets.get(id);
    }

    void requireDealtHuman(String id) {
        if (bots.contains(id) || !pockets.containsKey(id)) {
            throw new IllegalArgumentException("Choose a dealt human seat.");
        }
    }

    void requireDisclosureChoice(String id, boolean forfeited) {
        requireDealtHuman(id);
        Visibility state = visibility.get(id);
        boolean optionalMuck = state == Visibility.MUCKED && !forfeited;
        if (state != Visibility.HIDDEN && !optionalMuck) {
            throw new IllegalArgumentException("This seat cannot make a disclosure decision.");
        }
    }

    void exposeHiddenBots() {
        visibility.forEach((id, state) -> {
            if (bots.contains(id) && state == Visibility.HIDDEN) {
                showVoluntarily(id);
            }
        });
    }

    boolean anyTabled() { return visibility.containsValue(Visibility.SHOWDOWN_REVEALED); }

    boolean canBeatTabled(String id) {
        return visibility.entrySet().stream()
                .filter(entry -> entry.getValue() == Visibility.SHOWDOWN_REVEALED)
                .allMatch(entry -> evaluator.compare(holding(id), holding(entry.getKey())) >= 0);
    }

    private List<Card> holding(String id) {
        List<Card> cards = new ArrayList<>(board);
        cards.addAll(pockets.get(id));
        return cards;
    }

    void muck(String id) {
        if (visibility.put(id, Visibility.MUCKED) != Visibility.MUCKED) {
            history.muck(id);
        }
    }

    void table(String id) {
        expose(id, Visibility.SHOWDOWN_REVEALED);
    }

    void showVoluntarily(String id) {
        expose(id, Visibility.VOLUNTARILY_SHOWN);
    }

    private void expose(String id, Visibility state) {
        visibility.put(id, state);
        Optional<String> ranking = winners.contains(id) ? category(id) : Optional.empty();
        history.show(id, state.name(), pockets.get(id), ranking);
    }

    private Optional<String> category(String id) {
        List<Card> cards = holding(id);
        return cards.size() >= PokerHandEvaluator.HAND_SIZE
                ? Optional.of(evaluator.category(cards)) : Optional.empty();
    }

    void recordWinners(Map<String, Long> payouts) {
        payouts.forEach((id, amount) -> {
            if (amount > 0) {
                winners.add(id);
            }
        });
    }

    Map<String, List<Card>> winningCards() {
        Map<String, List<Card>> best = new LinkedHashMap<>();
        categories().keySet().forEach(id -> best.put(id, evaluator.winningCards(holding(id))));
        return Map.copyOf(best);
    }

    Map<String, String> categories() {
        Map<String, String> categories = new LinkedHashMap<>();
        shown().keySet().stream().filter(winners::contains).forEach(id ->
                category(id).ifPresent(name -> categories.put(id, name)));
        return Map.copyOf(categories);
    }
}
