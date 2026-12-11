package domain.model;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Exposed community cards and the remaining deck in deal order. */
public final class BoardState {
    private final List<Card> communityCards;
    private final List<Card> remainingDeck;
    private final Set<Card> cards;

    public BoardState(List<Card> communityCards, List<Card> remainingDeck) {
        this.communityCards = List.copyOf(communityCards);
        this.remainingDeck = List.copyOf(remainingDeck);
        this.cards = distinctCards();
    }

    private Set<Card> distinctCards() {
        Set<Card> distinct = new HashSet<>(communityCards);
        distinct.addAll(remainingDeck);
        int expectedCardCount = communityCards.size() + remainingDeck.size();
        if (distinct.size() != expectedCardCount) {
            throw new IllegalArgumentException("A physical card cannot occur in two locations.");
        }
        return Set.copyOf(distinct);
    }

    boolean contains(Card card) { return cards.contains(card); }

    List<Card> communityCards() { return communityCards; }

    List<Card> remainingDeck() { return remainingDeck; }
}
