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
        if (total.isEmpty()) {
            return false;
        }
        long fundedTotal = total.orElseThrow();
        long tableCeiling = ceilingExcluding(Optional.empty());
        return fundedTotal <= tableCeiling;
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
        Optional<String> selectedPlayerId = Optional.of(selected.getId());
        long tableCeiling = ceilingExcluding(selectedPlayerId);
        if (fundedTotal > tableCeiling) {
            return 0;
        }
        long remainingCapacity = tableCeiling - fundedTotal;
        long availableChips = chipsOutsideTable(selected);
        return Math.min(availableChips, remainingCapacity);
    }

    private boolean cannotCoverPotentialWinnings(Player selected, long fundedTotal) {
        long selectedStack = selected.getChipStack();
        long otherPlayersChips = fundedTotal - selectedStack;
        long maximumBalance = ceilingForOutsideChips(otherPlayersChips);
        long savedBalance = balances.balanceOfPlayer(selected.getId());
        return savedBalance > maximumBalance;
    }

    private Player playerWithId(String playerId) {
        Optional<Player> selected = roster.stream()
                .filter(player -> player.getId().equals(playerId))
                .findFirst();
        return selected.orElseThrow();
    }

    private long chipsOutsideTable(Player player) {
        long savedBalance = balances.balanceOfPlayer(player.getId());
        long tableStack = player.getChipStack();
        return savedBalance - tableStack;
    }

    static long ceilingForOutsideChips(long unreservedBalance) {
        long ceilingAfterAccountReserve = Long.MAX_VALUE - unreservedBalance;
        return ceilingAfterAccountReserve - REPLACEMENT_ALLOWANCE;
    }

    private long ceilingExcluding(Optional<String> excludedPlayerId) {
        long largestUnreservedBalance = 0;
        for (Player player : roster) {
            if (!isFundedHuman(player) || isExcluded(player, excludedPlayerId)) {
                continue;
            }
            long unreservedBalance = chipsOutsideTable(player);
            largestUnreservedBalance = Math.max(largestUnreservedBalance, unreservedBalance);
        }
        return ceilingForOutsideChips(largestUnreservedBalance);
    }

    private boolean isFundedHuman(Player player) {
        return player.getType() == PlayerType.HUMAN && player.getChipStack() > 0;
    }

    private boolean isExcluded(Player player, Optional<String> excludedPlayerId) {
        String playerId = player.getId();
        return excludedPlayerId.filter(playerId::equals).isPresent();
    }
}
