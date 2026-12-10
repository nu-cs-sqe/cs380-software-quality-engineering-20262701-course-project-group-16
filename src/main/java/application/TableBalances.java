package application;

import domain.model.GameState;
import domain.model.Player;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Seat-to-account assignments and the account totals carried from hand to hand. */
final class TableBalances {
    private final Map<String, String> accounts;
    private final Map<String, Long> balances;
    private final Map<String, Long> sessionNet;

    TableBalances(Map<String, String> accounts, Map<String, Long> balances,
            Map<String, Long> sessionNet) {
        this.accounts = Map.copyOf(accounts);
        this.balances = Map.copyOf(balances);
        this.sessionNet = Map.copyOf(sessionNet);
    }

    Map<String, String> accounts() { return accounts; }
    Map<String, Long> sessionNet() { return sessionNet; }
    Set<String> seatedAccountIds() { return Set.copyOf(accounts.values()); }

    TableBalances seatedIn(GameState hand) {
        Map<String, String> seated = new LinkedHashMap<>();
        for (Player player : hand.getPlayers()) {
            String id = player.getId();
            if (accounts.containsKey(id)) {
                seated.put(id, accounts.get(id));
            }
        }
        return new TableBalances(seated, balances, sessionNet);
    }

    void requireOpeningBalances() {
        boolean allSelected = balances.keySet().equals(seatedAccountIds());
        boolean underfunded = balances.values().stream()
                .anyMatch(chips -> chips < BuyInLimits.MINIMUM);
        if (!allSelected || underfunded) {
            throw new IllegalArgumentException(
                    "Selected accounts require at least " + BuyInLimits.MINIMUM + " chips.");
        }
    }

    void requireOpeningBuyIns(Map<String, Long> buyIns) {
        BuyInLimits.requireOpening(buyIns, balances);
    }

    TableBalances refreshed(Map<String, Long> loaded) {
        if (!loaded.keySet().equals(seatedAccountIds())) {
            throw new IllegalArgumentException("Every seated account requires a saved balance.");
        }
        return new TableBalances(accounts, loaded, sessionNet);
    }

    TableBalances recovered(String accountId, long balance) {
        Map<String, Long> loaded = new LinkedHashMap<>();
        seatedAccountIds().forEach(id -> loaded.put(id, balances.get(id)));
        loaded.put(accountId, balance);
        return refreshed(loaded);
    }

    void requireReservedFunds(Map<String, TableFunds> funds) {
        balances.forEach((id, balance) -> {
            if (balance < funds.get(id).getTableChips()) {
                throw new IllegalArgumentException("Saved balance is below reserved table chips.");
            }
        });
    }

    FundingCapacity capacity(List<Player> roster) {
        return new FundingCapacity(roster, this);
    }

    long balanceOfPlayer(String playerId) { return balanceOf(accounts.get(playerId)); }

    long balanceOf(String accountId) { return balances.get(accountId); }

    TableFunds funds(String accountId, long reserved, long capacity) {
        return new TableFunds(balanceOf(accountId), reserved,
                sessionNet.getOrDefault(accountId, 0L), capacity);
    }

    TableBalances afterPayment(HandCompletion hand) {
        Map<String, Long> updatedBalances = new LinkedHashMap<>(balances);
        Map<String, Long> updatedNet = new LinkedHashMap<>(sessionNet);
        hand.getAccounts().forEach((accountId, change) -> {
            updatedBalances.put(accountId, change.getBalanceAfter());
            long previous = updatedNet.getOrDefault(accountId, 0L);
            updatedNet.put(accountId, Math.addExact(previous, change.getNetChange()));
        });
        return new TableBalances(accounts, updatedBalances, updatedNet);
    }
}
