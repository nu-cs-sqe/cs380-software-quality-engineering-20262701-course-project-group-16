package application;

import domain.model.*;
import java.util.*;

/** Numeric headroom for payable winnings and replacement seats. */
final class FundingCapacity {
    private static final long REPLACEMENT_ALLOWANCE =
            BuyInLimits.DEFAULT * (GameConfig.SEAT_COUNT - 1);

    private final List<Player> roster;
    private final TableBalances balances;
    private final OptionalLong total;

    FundingCapacity(List<Player> roster, TableBalances balances) {
        this.roster = List.copyOf(roster);
        this.balances = balances;
        this.total = TableRoster.totalChips(this.roster);
    }

    boolean acceptsRoster() {
        return total.isPresent() && total.orElseThrow() <= ceilingExcluding(Optional.empty());
    }

    long maximumAddition(String selectedPlayerId) {
        if (total.isEmpty()) {
            return 0;
        }
        Player selected = playerWithId(selectedPlayerId);
        long fundedTotal = total.orElseThrow();
        if (cannotCoverPotentialWinnings(selected, fundedTotal)) {
            return 0;
        }
        return additionWithinTableLimit(selected, fundedTotal);
    }

    private long additionWithinTableLimit(Player selected, long fundedTotal) {
        long tableCeiling = ceilingExcluding(Optional.of(selected.getId()));
        if (fundedTotal > tableCeiling) {
            return 0;
        }
        long remainingCapacity = tableCeiling - fundedTotal;
        return Math.min(chipsOutsideTable(selected), remainingCapacity);
    }

    private boolean cannotCoverPotentialWinnings(Player selected, long fundedTotal) {
        long otherPlayersChips = fundedTotal - selected.getChipStack();
        long maximumBalance = ceilingForOutsideChips(otherPlayersChips);
        return balances.balanceOfPlayer(selected.getId()) > maximumBalance;
    }

    private Player playerWithId(String playerId) {
        return roster.stream().filter(player -> player.getId().equals(playerId))
                .findFirst().orElseThrow();
    }

    private long chipsOutsideTable(Player player) {
        return balances.balanceOfPlayer(player.getId()) - player.getChipStack();
    }

    static long ceilingForOutsideChips(long outside) {
        return Long.MAX_VALUE - outside - REPLACEMENT_ALLOWANCE;
    }

    private long ceilingExcluding(Optional<String> excludedPlayerId) {
        long largestOutsideBalance = roster.stream()
                .filter(player -> player.getType() == PlayerType.HUMAN)
                .filter(player -> player.getChipStack() > 0)
                .filter(player -> excludedPlayerId.filter(player.getId()::equals).isEmpty())
                .mapToLong(this::chipsOutsideTable).max().orElse(0);
        return ceilingForOutsideChips(Math.max(0, largestOutsideBalance));
    }
}
