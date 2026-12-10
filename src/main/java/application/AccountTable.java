package application;

import domain.model.*;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.*;
import java.util.stream.Collectors;

/** Owner-thread account-table bookkeeping. The store owns durable transactions and rewards. */
final class AccountTable {
    private final TableAccountStore store;
    private final String sessionId;
    private final TableBalances balances;
    private final Map<String, Long> startingStacks;
    private final Map<String, Long> topUps = new LinkedHashMap<>();

    private AccountTable(TableAccountStore store, String sessionId, TableBalances balances,
            GameState hand) {
        this.store = store;
        this.sessionId = sessionId;
        this.balances = balances.seatedIn(hand);
        this.startingStacks = TableRoster.startingStacks(hand);
    }

    static AccountTable open(TableAccountStore store, Map<String, String> accounts,
            GameState initial) {
        Map<String, Long> loaded = loadBalances(store, Set.copyOf(accounts.values()));
        TableBalances balances = new TableBalances(accounts, loaded, Map.of());
        balances.requireOpeningBalances();
        return new AccountTable(store, UUID.randomUUID().toString(), balances, initial);
    }

    private static Map<String, Long> loadBalances(TableAccountStore store, Set<String> accounts) {
        try {
            return store.getBalances(accounts);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    AccountTable withRecoveredBalance(GameState paid, Set<String> departed,
            String accountId, long balance) {
        return refreshWithBalances(paid, departed, balances.recovered(accountId, balance));
    }

    AccountTable refresh(GameState paid, Set<String> departed) {
        Map<String, Long> loaded = loadBalances(store, balances.seatedAccountIds());
        return refreshWithBalances(paid, departed, balances.refreshed(loaded));
    }

    private AccountTable refreshWithBalances(GameState paid, Set<String> departed,
            TableBalances refreshed) {
        refreshed.requireReservedFunds(displayedFunds(paid, departed, false));
        AccountTable next = new AccountTable(store, sessionId, refreshed, paid);
        next.topUps.putAll(topUps);
        next.requireCapacity(next.roster(paid, departed).preview());
        return next;
    }

    Map<String, Long> sessionNetChanges() { return balances.sessionNet(); }

    List<Player> openingRoster(GameState initial, Map<String, Long> buyIns) {
        balances.requireOpeningBuyIns(buyIns);
        return TableRoster.opening(initial, profileIds(), buyIns);
    }

    AccountTable begin(GameState hand) {
        return new AccountTable(store, sessionId, balances, hand);
    }

    Map<String, String> profileIds() { return balances.accounts(); }

    private TableRoster roster(GameState hand, Set<String> departed) {
        return new TableRoster(hand, departed, topUps);
    }

    Map<String, TableFunds> displayedFunds(GameState hand, Set<String> departed, boolean stopped) {
        TableRoster seats = roster(hand, departed);
        return hand.getPlayers().stream().filter(player -> profileIds().containsKey(player.getId()))
                .collect(Collectors.toUnmodifiableMap(this::accountOf,
                        player -> snapshot(seats, player, stopped)));
    }

    private String accountOf(Player player) { return profileIds().get(player.getId()); }

    private TableFunds snapshot(TableRoster seats, Player player, boolean stopped) {
        String accountId = accountOf(player);
        if (stopped || seats.hasReleased(player)) {
            return balances.funds(accountId, 0, 0);
        }
        long capacity = seats.canFundNextHand()
                ? balances.capacity(seats.preview()).maximumAddition(player.getId()) : 0;
        return balances.funds(accountId, seats.reservedChips(player), capacity);
    }

    void addChips(GameState paid, Set<String> departed, String account, long chips) {
        Player player = playerForAccount(paid, account);
        if (departed.contains(player.getId())) {
            throw new IllegalArgumentException("Choose an account that has not left.");
        }
        TableFunds funds = snapshot(roster(paid, departed), player, false);
        funds.requireTopUp(chips);
        topUps.merge(player.getId(), chips, Math::addExact);
    }

    private Player playerForAccount(GameState hand, String account) {
        return hand.getPlayers().stream().filter(player -> profileIds().containsKey(player.getId()))
                .filter(player -> account.equals(accountOf(player))).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown account."));
    }

    private void requireCapacity(List<Player> roster) {
        if (!balances.capacity(roster).acceptsRoster()) {
            throw new IllegalArgumentException("Funding needs room for winnings and replacements.");
        }
    }

    List<Player> nextRoster(GameState paid, Set<String> departed) {
        return roster(paid, departed).next();
    }

    boolean canContinue(GameState paid, Set<String> departed) {
        List<Player> next = roster(paid, departed).preview();
        List<Player> funded = next.stream().filter(player -> player.getChipStack() > 0)
                .collect(Collectors.toList());
        return funded.size() >= 2
                && funded.stream().anyMatch(player -> player.getType() == PlayerType.HUMAN)
                && balances.capacity(next).acceptsRoster();
    }

    HandCompletion completion(GameState paid, Map<String, CompletedStatistics> statistics) {
        return new HandCompletion(sessionId, paid.getHandId(),
                accountChanges(paid, statistics), botChanges(paid));
    }

    private Map<String, HandCompletion.AccountChange> accountChanges(GameState paid,
            Map<String, CompletedStatistics> statistics) {
        return paid.getPlayers().stream().filter(player -> player.getType() == PlayerType.HUMAN)
                .collect(Collectors.toMap(this::accountOf,
                        player -> accountChange(player, statistics.get(player.getId()))));
    }

    private Map<String, Long> botChanges(GameState paid) {
        return paid.getPlayers().stream().filter(player -> player.getType() == PlayerType.BOT)
                .collect(Collectors.toMap(Player::getId,
                        player -> stackChange(player).netChange()));
    }

    private HandCompletion.StackChange stackChange(Player player) {
        return new HandCompletion.StackChange(startingStacks.get(player.getId()),
                player.getChipStack());
    }

    private HandCompletion.AccountChange accountChange(Player player, CompletedStatistics stats) {
        String accountId = accountOf(player);
        return new HandCompletion.AccountChange(accountId, balances.balanceOf(accountId),
                stackChange(player), stats);
    }

    AccountTable afterPayment(HandCompletion hand, Settlement paid) {
        return new AccountTable(store, sessionId, balances.afterPayment(hand), paid.getState());
    }

    void save(HandCompletion hand) {
        try {
            store.save(hand);
        } catch (IOException failure) {
            throw new UncheckedIOException("Account hand could not be saved.", failure);
        }
    }
}
