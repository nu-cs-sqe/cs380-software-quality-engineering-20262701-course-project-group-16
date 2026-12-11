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
        Player player = seat.getPlayer();
        String id = player.getId();
        if (seat.isDealtSeat()) {
            Holding holding = new Holding(seat.getHoleCards());
            holdings.put(id, holding);
        }
        if (player.getType() == PlayerType.BOT) {
            bots.add(id);
        }
    }

    void deal(List<Card> dealt) {
        board = dealt;
        history.deal(board);
    }

    void exposeForRunout(List<PlayerState> live, int finalBoardSize) {
        for (PlayerState seat : live) {
            Player player = seat.getPlayer();
            table(player.getId());
        }
        int cardsDealt = board.size();
        if (cardsDealt < finalBoardSize) {
            Map<String, List<Card>> exposed = shown();
            runout = Map.of("from", cardsDealt, "shown", exposed);
        }
    }

    Map<String, Object> runout() { return runout; }

    boolean isBot(String id) { return bots.contains(id); }

    Map<String, Visibility> visibility() {
        Map<String, Visibility> visibilityByPlayer = new LinkedHashMap<>();
        holdings.forEach((id, hand) -> visibilityByPlayer.put(id, hand.visibility));
        return Map.copyOf(visibilityByPlayer);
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
        Holding hand = holdings.get(id);
        return hand.cards;
    }

    void requireDealtHuman(String id) {
        if (!isDealtHuman(id)) {
            throw new IllegalArgumentException("Choose a dealt human seat.");
        }
    }

    private boolean isDealtHuman(String id) {
        return !bots.contains(id) && holdings.containsKey(id);
    }

    boolean mayChangeDisclosure(String id, boolean forfeited) {
        if (!isDealtHuman(id)) {
            return false;
        }
        Holding hand = holdings.get(id);
        Visibility current = hand.visibility;
        if (current == Visibility.HIDDEN) {
            return true;
        }
        return current == Visibility.MUCKED && !forfeited;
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
            Holding opponentHand = opponent.getValue();
            if (!opponentHand.isTabled()) {
                continue;
            }
            List<Card> tabled = holding(opponent.getKey());
            int comparison = evaluator.compare(candidate, tabled);
            if (comparison < 0) {
                return false;
            }
        }
        return true;
    }

    private List<Card> holding(String id) {
        List<Card> cards = new ArrayList<>(board);
        Holding hand = holdings.get(id);
        cards.addAll(hand.cards);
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
        if (cards.size() < PokerHandEvaluator.HAND_SIZE) {
            return Optional.empty();
        }
        String category = evaluator.category(cards);
        return Optional.of(category);
    }

    void recordWinners(Map<String, Long> payouts) {
        holdings.forEach((id, hand) -> {
            long payout = payouts.getOrDefault(id, 0L);
            if (payout > 0) {
                hand.winner = true;
            }
        });
    }

    Map<String, List<Card>> winningCards() {
        Map<String, List<Card>> best = new LinkedHashMap<>();
        Map<String, String> publicCategories = categories();
        Set<String> publicWinners = publicCategories.keySet();
        for (String id : publicWinners) {
            List<Card> revealedHolding = holding(id);
            List<Card> winningFive = evaluator.winningCards(revealedHolding);
            best.put(id, winningFive);
        }
        return Map.copyOf(best);
    }

    Map<String, String> categories() {
        Map<String, String> categories = new LinkedHashMap<>();
        Set<String> exposed = shown().keySet();
        for (String id : exposed) {
            Holding hand = holdings.get(id);
            if (hand.winner) {
                Optional<String> category = category(id);
                category.ifPresent(name -> categories.put(id, name));
            }
        }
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
