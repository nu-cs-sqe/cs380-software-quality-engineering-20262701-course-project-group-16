package domain.model;

import java.util.ArrayList;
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
        return Integer.compare(bestFive(firstCards), bestFive(secondCards));
    }

    /** Classifies a shown holding on a flop, turn or river using the same five-card score. */
    public String category(List<Card> cards) {
        validateShown(cards);
        int score = bestFive(cards);
        for (int digit = 0; digit < HAND_SIZE; digit++) {
            score /= RANK_RADIX;
        }
        return Category.values()[score].name();
    }

    /** Returns one actual best five. Input order breaks equivalent subset ties. */
    public List<Card> winningCards(List<Card> cards) {
        validateShown(cards);
        int highest = bestFive(cards);
        List<Card> best = new ArrayList<>(cards);
        for (int index = best.size() - 1; index >= 0 && best.size() > HAND_SIZE; index--) {
            Card removed = best.remove(index);
            if (bestFive(best) != highest) {
                best.add(index, removed);
            }
        }
        return List.copyOf(best);
    }

    private static void validateShown(List<Card> cards) {
        if (cards.size() < HAND_SIZE || cards.size() > COMPLETE_HOLDING_SIZE) {
            throw new IllegalArgumentException("Use five to seven cards.");
        }
        requireDistinct(cards);
    }

    static int bestFive(List<Card> cards) {
        int count = cards.size();
        int best = 0;
        // Increasing indices visit each five-card subset exactly once.
        for (int firstIndex = 0; firstIndex < count - 4; firstIndex++) {
            for (int secondIndex = firstIndex + 1; secondIndex < count - 3; secondIndex++) {
                for (int thirdIndex = secondIndex + 1; thirdIndex < count - 2; thirdIndex++) {
                    for (int fourthIndex = thirdIndex + 1; fourthIndex < count - 1;
                            fourthIndex++) {
                        for (int fifthIndex = fourthIndex + 1; fifthIndex < count; fifthIndex++) {
                            int candidateScore = rankFive(cards.get(firstIndex),
                                    cards.get(secondIndex), cards.get(thirdIndex),
                                    cards.get(fourthIndex), cards.get(fifthIndex));
                            best = Math.max(best, candidateScore);
                        }
                    }
                }
            }
        }
        return best;
    }

    private static int rankFive(Card... cards) {
        int[] counts = countRanks(cards);
        List<Integer> ranks = ranksByMultiplicity(counts);
        if (ranks.size() == HAND_SIZE) {
            return rankDistinctCards(cards, ranks);
        }
        return score(matchingRankCategory(counts, ranks), ranks);
    }

    private static int rankDistinctCards(Card[] cards, List<Integer> ranks) {
        boolean flush = isFlush(cards);
        int straightHigh = straightHighCard(ranks);
        if (straightHigh > 0) {
            Category category = flush ? Category.STRAIGHT_FLUSH : Category.STRAIGHT;
            return score(category, List.of(straightHigh));
        }
        return score(flush ? Category.FLUSH : Category.HIGH_CARD, ranks);
    }

    private static Category matchingRankCategory(int[] counts, List<Integer> ranks) {
        int largestGroup = counts[ranks.get(0)];
        int secondGroup = counts[ranks.get(1)];
        if (largestGroup == QUAD_SIZE) {
            return Category.FOUR_OF_A_KIND;
        }
        if (largestGroup == TRIP_SIZE) {
            return secondGroup == PAIR_SIZE ? Category.FULL_HOUSE : Category.THREE_OF_A_KIND;
        }
        return secondGroup == PAIR_SIZE ? Category.TWO_PAIR : Category.ONE_PAIR;
    }

    private static int[] countRanks(Card[] cards) {
        int[] counts = new int[RANK_RADIX];
        for (Card card : cards) {
            counts[card.getRank().highCardValue()]++;
        }
        return counts;
    }

    private static boolean isFlush(Card[] cards) {
        Suit firstSuit = cards[0].getSuit();
        for (Card card : cards) {
            if (card.getSuit() != firstSuit) {
                return false;
            }
        }
        return true;
    }

    private static List<Integer> ranksByMultiplicity(int[] counts) {
        List<Integer> groups = new ArrayList<>();
        for (int rank = Rank.ACE.highCardValue(); rank >= Rank.TWO.highCardValue(); rank--) {
            if (counts[rank] > 0) {
                groups.add(rank);
            }
        }
        groups.sort((left, right) -> counts[left] == counts[right]
                ? Integer.compare(right, left) : Integer.compare(counts[right], counts[left]));
        return groups;
    }

    private static int straightHighCard(List<Integer> descendingRanks) {
        int highest = descendingRanks.get(0);
        int lowest = descendingRanks.get(HAND_SIZE - 1);
        if (highest - lowest == HAND_SIZE - 1) {
            return highest;
        }
        // With five distinct ranks, an ace followed by a five can only be A-5-4-3-2.
        int nextHighest = descendingRanks.get(1);
        return highest == Rank.ACE.highCardValue() && nextHighest == Rank.FIVE.highCardValue()
                ? nextHighest : 0;
    }

    private static int score(Category category, List<Integer> tieBreakers) {
        // Base 15 preserves the category and lexicographic rank order.
        int result = category.ordinal();
        for (int position = 0; position < HAND_SIZE; position++) {
            int rank = position < tieBreakers.size() ? tieBreakers.get(position) : 0;
            result = result * RANK_RADIX + rank;
        }
        return result;
    }

    static void validate(List<Card> cards) {
        if (cards.size() != COMPLETE_HOLDING_SIZE) {
            throw new IllegalArgumentException("A holding must contain exactly seven cards.");
        }
        requireDistinct(cards);
    }

    private static void requireDistinct(List<Card> cards) {
        Set<Card> unique = new HashSet<>();
        for (Card card : cards) {
            if (!unique.add(card)) {
                throw new IllegalArgumentException("A holding must not contain duplicate cards.");
            }
        }
    }
}
