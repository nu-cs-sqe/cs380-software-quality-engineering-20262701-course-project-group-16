package domain.model;

import java.util.ArrayList;
import java.util.IntSummaryStatistics;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.stream.IntStream;

/** Exact river guarantees derived from public cards and the acting player's own holding. */
public final class RiverOutcomeEvaluator {
    private static final int SECOND_HOLE_INDEX = GameConfig.RIVER_BOARD_SIZE + 1;

    private final PokerHandEvaluator evaluator = new PokerHandEvaluator();

    public enum Outcome {
        BOARD_LOCKED_TIE, GUARANTEED_WIN, GUARANTEED_TIE, GUARANTEED_NON_LOSS, GUARANTEED_LOSS,
        UNCERTAIN
    }

    public Outcome evaluate(List<Card> board, List<Card> holeCards, BooleanSupplier cancelled) {
        List<Card> own = requireRiverHolding(board, holeCards);
        List<Card> unseen = Deck.standardCards();
        unseen.removeAll(board);
        RiverSearch search = new RiverSearch(board, cancelled);
        if (search.isBoardLocked(unseen)) {
            return Outcome.BOARD_LOCKED_TIE;
        }

        unseen.removeAll(holeCards);
        IntStream candidateRanks = search.candidateRanks(unseen);
        IntSummaryStatistics opponentRanks = candidateRanks.summaryStatistics();
        int ownRank = evaluator.bestFive(own);
        return classify(ownRank, opponentRanks);
    }

    private List<Card> requireRiverHolding(List<Card> board, List<Card> holeCards) {
        if (board.size() != GameConfig.RIVER_BOARD_SIZE) {
            throw new IllegalArgumentException("A river outcome requires a complete board.");
        }
        List<Card> own = new ArrayList<>(board);
        own.addAll(holeCards);
        evaluator.validate(own);
        return own;
    }

    Outcome classify(int ownRank, IntSummaryStatistics opponents) {
        int bestOpponentRank = opponents.getMax();
        if (ownRank > bestOpponentRank) {
            return Outcome.GUARANTEED_WIN;
        }
        int weakestOpponentRank = opponents.getMin();
        if (ownRank < weakestOpponentRank) {
            return Outcome.GUARANTEED_LOSS;
        }
        if (ownRank != bestOpponentRank) {
            return Outcome.UNCERTAIN;
        }
        if (ownRank == weakestOpponentRank) {
            return Outcome.GUARANTEED_TIE;
        }
        return Outcome.GUARANTEED_NON_LOSS;
    }

    /** Enumerates possible opponents for this board, checking cancellation between groups. */
    private final class RiverSearch {
        private final List<Card> board;
        private final BooleanSupplier cancelled;

        private RiverSearch(List<Card> board, BooleanSupplier cancelled) {
            this.board = board;
            this.cancelled = cancelled;
        }

        private boolean isBoardLocked(List<Card> unseen) {
            int boardRank = evaluator.bestFive(board);
            IntStream possibleRanks = candidateRanks(unseen);
            return possibleRanks.noneMatch(rank -> rank > boardRank);
        }

        private IntStream candidateRanks(List<Card> available) {
            int lastIndex = available.size() - 1;
            IntStream firstCardIndices = IntStream.range(0, lastIndex);
            return firstCardIndices.flatMap(first -> ranksWithFirstCard(available, first));
        }

        private IntStream ranksWithFirstCard(List<Card> available, int first) {
            requireSearchActive();
            int firstPartnerIndex = first + 1;
            List<Card> holding = new ArrayList<>(board);
            Card firstCard = available.get(first);
            holding.add(firstCard);
            Card firstPartner = available.get(firstPartnerIndex);
            holding.add(firstPartner);
            IntStream partnerIndices = IntStream.range(firstPartnerIndex, available.size());
            return partnerIndices.map(second -> {
                Card partner = available.get(second);
                holding.set(SECOND_HOLE_INDEX, partner);
                return evaluator.bestFive(holding);
            });
        }

        private void requireSearchActive() {
            if (shouldStop()) {
                throw new CancellationException("River outcome calculation was cancelled.");
            }
        }

        private boolean shouldStop() {
            if (cancelled.getAsBoolean()) {
                return true;
            }
            Thread worker = Thread.currentThread();
            return worker.isInterrupted();
        }
    }
}
