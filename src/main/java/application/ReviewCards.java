package application;

import application.ReviewedHand.Visibility;
import domain.model.*;
import java.util.*;

/** Tracks private holdings and records each change to the publicly visible cards. */
final class ReviewCards {
    private final Map<String, Holding> holdings = new LinkedHashMap<>();
    private final Set<String> bots = new HashSet<>();
    private final PokerHandEvaluator evaluator = new PokerHandEvaluator();
    private final HandHistory history;
    private List<Card> board = List.of();
    private Map<String, Object> runout = Map.of();

    ReviewCards(List<PlayerState> seats, HandHistory history) {
        this.history = history;
        seats.forEach(this::registerSeat);
    }

    private void registerSeat(PlayerState seat) {
        String id = seat.getPlayer().getId();
        if (seat.isDealtSeat()) {
            holdings.put(id, new Holding(seat.getHoleCards()));
        }
        if (seat.getPlayer().getType() == PlayerType.BOT) {
            bots.add(id);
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

    Map<String, Visibility> visibility() {
        Map<String, Visibility> result = new LinkedHashMap<>();
        holdings.forEach((id, hand) -> result.put(id, hand.visibility));
        return Map.copyOf(result);
    }

    Map<String, List<Card>> shown() {
        Map<String, List<Card>> publicCards = new LinkedHashMap<>();
        holdings.forEach((id, hand) -> {
            if (hand.isShown()) {
                publicCards.put(id, hand.cards);
            }
        });
        return Map.copyOf(publicCards);
    }

    List<Card> ownerCards(String id) {
        requireDealtHuman(id);
        return holdings.get(id).cards;
    }

    void requireDealtHuman(String id) {
        if (bots.contains(id) || !holdings.containsKey(id)) {
            throw new IllegalArgumentException("Choose a dealt human seat.");
        }
    }

    boolean mayChangeDisclosure(String id, boolean forfeited) {
        if (bots.contains(id) || !holdings.containsKey(id)) {
            return false;
        }
        Visibility current = holdings.get(id).visibility;
        return current == Visibility.HIDDEN
                || (current == Visibility.MUCKED && !forfeited);
    }

    void exposeHiddenBots() {
        holdings.forEach((id, hand) -> {
            if (bots.contains(id) && hand.visibility == Visibility.HIDDEN) {
                showVoluntarily(id);
            }
        });
    }

    boolean anyTabled() {
        return holdings.values().stream().anyMatch(Holding::isTabled);
    }

    boolean canBeatTabled(String id) {
        List<Card> candidate = holding(id);
        for (Map.Entry<String, Holding> opponent : holdings.entrySet()) {
            if (opponent.getValue().isTabled()) {
                List<Card> tabled = holding(opponent.getKey());
                if (evaluator.compare(candidate, tabled) < 0) {
                    return false;
                }
            }
        }
        return true;
    }

    private List<Card> holding(String id) {
        List<Card> cards = new ArrayList<>(board);
        cards.addAll(holdings.get(id).cards);
        return cards;
    }

    void muck(String id) {
        Holding hand = holdings.get(id);
        if (hand.visibility != Visibility.MUCKED) {
            hand.visibility = Visibility.MUCKED;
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
        Holding hand = holdings.get(id);
        hand.visibility = state;
        Optional<String> ranking = hand.winner ? category(id) : Optional.empty();
        history.show(id, state.name(), hand.cards, ranking);
    }

    private Optional<String> category(String id) {
        List<Card> cards = holding(id);
        return cards.size() >= PokerHandEvaluator.HAND_SIZE
                ? Optional.of(evaluator.category(cards)) : Optional.empty();
    }

    void recordWinners(Map<String, Long> payouts) {
        holdings.forEach((id, hand) -> {
            if (payouts.getOrDefault(id, 0L) > 0) {
                hand.winner = true;
            }
        });
    }

    Map<String, List<Card>> winningCards() {
        Map<String, List<Card>> best = new LinkedHashMap<>();
        Set<String> publicWinners = categories().keySet();
        for (String id : publicWinners) {
            List<Card> revealedHolding = holding(id);
            List<Card> winningFive = evaluator.winningCards(revealedHolding);
            best.put(id, winningFive);
        }
        return Map.copyOf(best);
    }

    Map<String, String> categories() {
        Map<String, String> categories = new LinkedHashMap<>();
        shown().keySet().stream().filter(id -> holdings.get(id).winner).forEach(id ->
                category(id).ifPresent(name -> categories.put(id, name)));
        return Map.copyOf(categories);
    }

    private static class Holding {
        private final List<Card> cards;
        private Visibility visibility = Visibility.HIDDEN;
        private boolean winner;

        Holding(List<Card> cards) {
            this.cards = List.copyOf(cards);
        }

        boolean isTabled() { return visibility == Visibility.SHOWDOWN_REVEALED; }

        boolean isShown() { return isTabled() || visibility == Visibility.VOLUNTARILY_SHOWN; }
    }
}
