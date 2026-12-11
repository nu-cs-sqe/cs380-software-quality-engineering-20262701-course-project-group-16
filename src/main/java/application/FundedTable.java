package application;

import domain.model.*;
import java.util.*;

/** Tracks funded seats and completed results from the opening buy-ins until the table closes. */
final class FundedTable {
    private AccountTable accounts;
    private MatchStatistics totals;
    private final Set<String> departed = new HashSet<>();
    private boolean stopped;

    FundedTable(AccountTable accounts, GameState opening) {
        this.accounts = accounts;
        totals = new MatchStatistics(opening);
    }

    boolean hasDeparted(String playerId) { return departed.contains(playerId); }

    void retire(String playerId) { departed.add(playerId); }

    boolean canContinue(GameState paid) {
        return !stopped && accounts.canContinue(paid, departed);
    }

    List<Player> nextRoster(GameState paid) {
        return accounts.nextRoster(paid, departed);
    }

    void beginHand(AccountTable openingAccounts) { accounts = openingAccounts; }

    PreparedSettlement prepare(HandPayment payment, long nextRevision) {
        return new PreparedSettlement(payment, totals, accounts, nextRevision);
    }

    void publishPayment(PreparedSettlement prepared) {
        accounts = prepared.paidTable();
        totals = prepared.completed();
    }

    Map<String, StatisticsView> statistics() { return totals.snapshot(); }

    Map<String, TableFunds> funds(GameState hand) {
        return accounts.displayedFunds(hand, departed, stopped);
    }

    void addChips(GameState paid, String accountId, long chips) {
        accounts.addChips(paid, departed, accountId, chips);
    }

    void refresh(GameState paid) { accounts = accounts.refresh(paid, departed); }

    void recover(GameState paid, String accountId, long balance) {
        accounts = accounts.withRecoveredBalance(paid, departed, accountId, balance);
    }

    boolean acceptsRecovery(GameState hand, String accountId) {
        if (stopped) {
            return false;
        }
        Map<String, TableFunds> seatedFunds = funds(hand);
        return seatedFunds.containsKey(accountId);
    }

    AccountTable accounts() { return accounts; }
    boolean isStopped() { return stopped; }
    void close() { stopped = true; }
}
