package domain.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Standard high-hand Hold'em comparison using the best five of seven cards.
 * The 21 five-card combinations are ranked without modifying either input.
 */
public final class PokerHandEvaluator implements HandEvaluator {
    public static final int HAND_SIZE = 5;
    private static final int COMPLETE_HOLDING_SIZE = 7;
    private static final int RANK_RADIX = Rank.ACE.highCardValue() + 1;
    private static final int PAIR_SIZE = 2;
    private static final int TRIP_SIZE = 3;
    private static final int QUAD_SIZE = 4;

    // The ordinal is the most significant digit in a hand score, from weakest to strongest.
    private enum Category {
        HIGH_CARD, ONE_PAIR, TWO_PAIR, THREE_OF_A_KIND, STRAIGHT, FLUSH, FULL_HOUSE,
        FOUR_OF_A_KIND, STRAIGHT_FLUSH
    }

    @Override
    public int compare(List<Card> firstCards, List<Card> secondCards) {
        validate(firstCards);
        validate(secondCards);
        int firstScore = bestFive(firstCards);
        int secondScore = bestFive(secondCards);
        return Integer.compare(firstScore, secondScore);
    }

    /** Classifies a shown holding on a flop, turn or river using the same five-card score. */
    public String category(List<Card> cards) {
        validateShown(cards);
        int bestScore = bestFive(cards);
        Category category = categoryOf(bestScore);
        return category.name();
    }

    private Category categoryOf(int score) {
        int categoryDigit = score;
        for (int digit = 0; digit < HAND_SIZE; digit++) {
            categoryDigit /= RANK_RADIX;
        }
        return Category.values()[categoryDigit];
    }

    /** Returns one actual best five. Input order breaks equivalent subset ties. */
    public List<Card> winningCards(List<Card> cards) {
        validateShown(cards);
        int winningScore = bestFive(cards);
        List<Card> remaining = new ArrayList<>(cards);
        int lastIndex = remaining.size() - 1;
        for (int index = lastIndex; index >= 0; index--) {
            if (remaining.size() <= HAND_SIZE) {
                break;
            }
            Card candidate = remaining.remove(index);
            int scoreWithoutCard = bestFive(remaining);
            if (scoreWithoutCard != winningScore) {
                remaining.add(index, candidate);
            }
        }
        return List.copyOf(remaining);
    }

    private void validateShown(List<Card> cards) {
        int cardCount = cards.size();
        if (cardCount < HAND_SIZE || cardCount > COMPLETE_HOLDING_SIZE) {
            throw new IllegalArgumentException("Use five to seven cards.");
        }
        requireDistinct(cards);
    }

    int bestFive(List<Card> cards) {
        FiveCardSearch search = new FiveCardSearch(cards);
        return search.bestStartingAt(0, 0);
    }

    /** Selects cards in input order so each five-card combination is scored once. */
    private final class FiveCardSearch {
        private final List<Card> holding;
        private final Card[] chosen = new Card[HAND_SIZE];

        private FiveCardSearch(List<Card> holding) {
            this.holding = holding;
        }

        private int bestStartingAt(int nextIndex, int chosenCount) {
            if (chosenCount == HAND_SIZE) {
                return rankFive(chosen);
            }
            int cardsNeeded = HAND_SIZE - chosenCount;
            int holdingSize = holding.size();
            int lastChoice = holdingSize - cardsNeeded;
            int nextChosenCount = chosenCount + 1;
            int best = 0;
            for (int index = nextIndex; index <= lastChoice; index++) {
                Card candidate = holding.get(index);
                chosen[chosenCount] = candidate;
                int followingIndex = index + 1;
                int bestWithThisCard = bestStartingAt(followingIndex, nextChosenCount);
                best = Math.max(best, bestWithThisCard);
            }
            return best;
        }
    }

    private int rankFive(Card[] cards) {
        int[] counts = countRanks(cards);
        List<Integer> ranks = ranksByMultiplicity(counts);
        if (ranks.size() == HAND_SIZE) {
            return rankDistinctCards(cards, ranks);
        }
        Category category = matchingRankCategory(counts, ranks);
        return score(category, ranks);
    }

    private int rankDistinctCards(Card[] cards, List<Integer> ranks) {
        boolean flush = isFlush(cards);
        int straightHigh = straightHighCard(ranks);
        if (straightHigh > 0) {
            Category category = flush ? Category.STRAIGHT_FLUSH : Category.STRAIGHT;
            List<Integer> straightTieBreaker = List.of(straightHigh);
            return score(category, straightTieBreaker);
        }
        Category category = flush ? Category.FLUSH : Category.HIGH_CARD;
        return score(category, ranks);
    }

    private Category matchingRankCategory(int[] counts, List<Integer> ranks) {
        int mostFrequentRank = ranks.get(0);
        int largestGroupSize = counts[mostFrequentRank];
        int nextMostFrequentRank = ranks.get(1);
        int secondGroupSize = counts[nextMostFrequentRank];
        if (largestGroupSize == QUAD_SIZE) {
            return Category.FOUR_OF_A_KIND;
        }
        boolean secondGroupIsPair = secondGroupSize == PAIR_SIZE;
        if (largestGroupSize == TRIP_SIZE) {
            return secondGroupIsPair ? Category.FULL_HOUSE : Category.THREE_OF_A_KIND;
        }
        return secondGroupIsPair ? Category.TWO_PAIR : Category.ONE_PAIR;
    }

    private int[] countRanks(Card[] cards) {
        int[] counts = new int[RANK_RADIX];
        for (Card card : cards) {
            Rank rank = card.getRank();
            int rankValue = rank.highCardValue();
            counts[rankValue]++;
        }
        return counts;
    }

    private boolean isFlush(Card[] cards) {
        Suit firstSuit = cards[0].getSuit();
        for (Card card : cards) {
            if (card.getSuit() != firstSuit) {
                return false;
            }
        }
        return true;
    }

    private List<Integer> ranksByMultiplicity(int[] counts) {
        List<Integer> groups = new ArrayList<>();
        int highAce = Rank.ACE.highCardValue();
        int lowRank = Rank.TWO.highCardValue();
        for (int rank = highAce; rank >= lowRank; rank--) {
            if (counts[rank] > 0) {
                groups.add(rank);
            }
        }
        // Stable sorting keeps equally frequent ranks in descending rank order.
        Comparator<Integer> byFrequency = Comparator.comparingInt(rank -> counts[rank]);
        groups.sort(byFrequency.reversed());
        return groups;
    }

    private int straightHighCard(List<Integer> descendingRanks) {
        int highest = descendingRanks.get(0);
        int lastRankIndex = HAND_SIZE - 1;
        int lowest = descendingRanks.get(lastRankIndex);
        int span = highest - lowest;
        if (span == lastRankIndex) {
            return highest;
        }
        // With five distinct ranks, an ace followed by a five can only be A-5-4-3-2.
        int nextHighest = descendingRanks.get(1);
        if (highest != Rank.ACE.highCardValue()) {
            return 0;
        }
        if (nextHighest != Rank.FIVE.highCardValue()) {
            return 0;
        }
        return nextHighest;
    }

    private int score(Category category, List<Integer> tieBreakers) {
        // Base 15 preserves the category and lexicographic rank order.
        int encodedScore = category.ordinal();
        for (int position = 0; position < HAND_SIZE; position++) {
            int rankDigit = position < tieBreakers.size() ? tieBreakers.get(position) : 0;
            int shiftedScore = encodedScore * RANK_RADIX;
            encodedScore = shiftedScore + rankDigit;
        }
        return encodedScore;
    }

    void validate(List<Card> cards) {
        if (cards.size() != COMPLETE_HOLDING_SIZE) {
            throw new IllegalArgumentException("A holding must contain exactly seven cards.");
        }
        requireDistinct(cards);
    }

    private void requireDistinct(List<Card> cards) {
        Set<Card> unique = new HashSet<>(cards);
        if (unique.size() != cards.size()) {
            throw new IllegalArgumentException("A holding must not contain duplicate cards.");
        }
    }
}
