package application;

import domain.model.GameConfig;
import domain.model.Player;
import domain.model.PlayerType;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;

/** Numeric headroom for payable winnings and replacement seats, separate from buy-in policy. */
final class FundingCapacity {
    private static final long REPLACEMENT_ALLOWANCE =
            BuyInLimits.DEFAULT * (GameConfig.SEAT_COUNT - 1);

    private FundingCapacity() { }

    static boolean accepts(List<Player> roster, Map<String, String> accounts,
            Map<String, Long> balances) {
        OptionalLong total = TableRoster.totalChips(roster);
        return total.isPresent() && total.orElseThrow()
                <= ceiling(roster, accounts, balances, Optional.empty());
    }

    static long maximumAddition(List<Player> fundedRoster,
            Map<String, String> accountIdsByPlayerId, Map<String, Long> balancesByAccountId,
            String selectedPlayerId) {
        OptionalLong total = TableRoster.totalChips(fundedRoster);
        if (total.isEmpty()) {
            return 0;
        }
        Player selected = fundedRoster.stream()
                .filter(player -> player.getId().equals(selectedPlayerId))
                .findFirst().orElseThrow();
        String selectedAccountId = accountIdsByPlayerId.get(selectedPlayerId);
        long balance = balancesByAccountId.get(selectedAccountId);
        long fundedTableTotal = total.orElseThrow();
        long otherPlayersChips = fundedTableTotal - selected.getChipStack();
        if (balance > Long.MAX_VALUE - otherPlayersChips - REPLACEMENT_ALLOWANCE) {
            return 0;
        }
        long safeTableCeiling = ceiling(fundedRoster, accountIdsByPlayerId,
                balancesByAccountId, Optional.of(selectedPlayerId));
        if (fundedTableTotal > safeTableCeiling) {
            return 0;
        }
        long unreservedAccountChips = balance - selected.getChipStack();
        long tableHeadroom = safeTableCeiling - fundedTableTotal;
        return Math.min(unreservedAccountChips, tableHeadroom);
    }

    static long ceilingForOutsideChips(long outside) {
        return Long.MAX_VALUE - outside - REPLACEMENT_ALLOWANCE;
    }

    private static long ceiling(List<Player> roster, Map<String, String> accounts,
            Map<String, Long> balances, Optional<String> selected) {
        long limit = Long.MAX_VALUE - REPLACEMENT_ALLOWANCE;
        for (Player player : roster) {
            if (player.getType() == PlayerType.HUMAN && player.getChipStack() > 0
                    && selected.filter(player.getId()::equals).isEmpty()) {
                String accountId = accounts.get(player.getId());
                long accountBalance = balances.get(accountId);
                long chipsOutsideTable = accountBalance - player.getChipStack();
                long accountCeiling = ceilingForOutsideChips(chipsOutsideTable);

                limit = Math.min(limit, accountCeiling);
            }
        }
        return limit;
    }
}
