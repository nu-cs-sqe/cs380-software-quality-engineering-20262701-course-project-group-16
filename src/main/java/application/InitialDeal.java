package application;

import domain.model.*;
import java.util.*;

/** Deals a new deck into an initialized table; never owns match setup or player counts. */
final class InitialDeal {
    private final Random random;

    InitialDeal(Random random) {
        this.random = random;
    }

    GameState deal(GameState table) {
        Deck deck = new Deck(random);
        deck.shuffle();
        List<List<Card>> hands = dealHoleCards(table, deck);
        List<PlayerState> players = playersWithCards(table, hands);
        int undealtCardCount = deck.remainingCards();
        List<Card> remainingDeck = deck.deal(undealtCardCount);
        return table.afterInitialDeal(players, remainingDeck);
    }

    private List<List<Card>> dealHoleCards(GameState table, Deck deck) {
        GameConfig config = table.getConfig();
        int seatCount = config.getSeatCount();
        List<List<Card>> hands = emptyHands(seatCount);
        for (int round = 0; round < GameConfig.HOLE_CARDS_PER_PLAYER; round++) {
            dealClockwise(table, hands, deck);
        }
        return hands;
    }

    private List<List<Card>> emptyHands(int seatCount) {
        List<List<Card>> hands = new ArrayList<>();
        for (int seat = 0; seat < seatCount; seat++) {
            hands.add(new ArrayList<>());
        }
        return hands;
    }

    private void dealClockwise(GameState table, List<List<Card>> hands, Deck deck) {
        int seatCount = hands.size();
        int dealerSeat = table.getDealerSeat();
        List<PlayerState> players = table.getPlayerStates();
        for (int distance = 1; distance <= seatCount; distance++) {
            int seat = (dealerSeat + distance) % seatCount;
            PlayerState player = players.get(seat);
            if (!player.isDealtSeat()) {
                continue;
            }
            List<Card> holeCards = hands.get(seat);
            List<Card> nextCard = deck.deal(1);
            holeCards.addAll(nextCard);
        }
    }

    private List<PlayerState> playersWithCards(GameState table, List<List<Card>> hands) {
        List<PlayerState> players = new ArrayList<>();
        for (PlayerState before : table.getPlayerStates()) {
            Player player = before.getPlayer();
            PlayerStatus status = before.getStatus();
            List<Card> holeCards = hands.get(player.getSeat());
            PlayerState dealt = new PlayerState(player, status, holeCards,
                    before.getRoundContribution(), before.getHandContribution());
            players.add(dealt);
        }
        return players;
    }
}
