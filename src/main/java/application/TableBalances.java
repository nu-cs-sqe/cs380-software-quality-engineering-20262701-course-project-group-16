package application;

import domain.model.*;
import java.util.*;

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
            String playerId = player.getId();
            if (accounts.containsKey(playerId)) {
                String accountId = accounts.get(playerId);
                seated.put(playerId, accountId);
            }
        }
        return new TableBalances(seated, balances, sessionNet);
    }

    void requireOpeningBalances() {
        Set<String> savedAccounts = balances.keySet();
        boolean hasAllSelectedBalances = savedAccounts.equals(seatedAccountIds());
        boolean underfunded = balances.values().stream()
                .anyMatch(chips -> chips < BuyInLimits.MINIMUM);
        if (!hasAllSelectedBalances || underfunded) {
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
        for (String seatedAccountId : seatedAccountIds()) {
            Long savedBalance = balances.get(seatedAccountId);
            loaded.put(seatedAccountId, savedBalance);
        }
        loaded.put(accountId, balance);
        return refreshed(loaded);
    }

    void requireReservedFunds(Map<String, TableFunds> funds) {
        balances.forEach((accountId, savedBalance) -> {
            long reservedChips = funds.get(accountId).getTableChips();
            if (savedBalance < reservedChips) {
                throw new IllegalArgumentException("Saved balance is below reserved table chips.");
            }
        });
    }

    FundingCapacity capacity(List<Player> roster) {
        return new FundingCapacity(roster, this);
    }

    long balanceOfPlayer(String playerId) {
        String accountId = accounts.get(playerId);
        return balanceOf(accountId);
    }

    long balanceOf(String accountId) { return balances.get(accountId); }

    TableFunds funds(String accountId, long reserved, long capacity) {
        long savedBalance = balanceOf(accountId);
        long netChange = sessionNet.getOrDefault(accountId, 0L);
        return new TableFunds(savedBalance, reserved, netChange, capacity);
    }

    TableBalances afterPayment(HandCompletion hand) {
        Map<String, Long> updatedBalances = new LinkedHashMap<>(balances);
        Map<String, Long> updatedNet = new LinkedHashMap<>(sessionNet);
        hand.getAccounts().forEach((accountId, change) -> {
            long savedBalance = change.getBalanceAfter();
            updatedBalances.put(accountId, savedBalance);
            long previousNet = updatedNet.getOrDefault(accountId, 0L);
            long handNet = change.getNetChange();
            long nextNet = Math.addExact(previousNet, handNet);
            updatedNet.put(accountId, nextNet);
        });
        return new TableBalances(accounts, updatedBalances, updatedNet);
    }
}
