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
        IntSummaryStatistics possible = search.candidateRanks(unseen).summaryStatistics();
        return classify(evaluator.bestFive(own), possible);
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
        if (ownRank > opponents.getMax()) {
            return Outcome.GUARANTEED_WIN;
        }
        if (ownRank < opponents.getMin()) {
            return Outcome.GUARANTEED_LOSS;
        }
        if (ownRank == opponents.getMax()) {
            return opponents.getMin() == ownRank ? Outcome.GUARANTEED_TIE
                    : Outcome.GUARANTEED_NON_LOSS;
        }
        return Outcome.UNCERTAIN;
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
            return candidateRanks(unseen).noneMatch(rank -> rank > boardRank);
        }

        private IntStream candidateRanks(List<Card> available) {
            return IntStream.range(0, available.size() - 1)
                    .flatMap(first -> ranksWithFirstCard(available, first));
        }

        private IntStream ranksWithFirstCard(List<Card> available, int first) {
            requireSearchActive();
            List<Card> holding = new ArrayList<>(board);
            holding.add(available.get(first));
            holding.add(available.get(first + 1));
            return IntStream.range(first + 1, available.size()).map(second -> {
                holding.set(SECOND_HOLE_INDEX, available.get(second));
                return evaluator.bestFive(holding);
            });
        }

        private void requireSearchActive() {
            if (cancelled.getAsBoolean() || Thread.currentThread().isInterrupted()) {
                throw new CancellationException("River outcome calculation was cancelled.");
            }
        }
    }
}
