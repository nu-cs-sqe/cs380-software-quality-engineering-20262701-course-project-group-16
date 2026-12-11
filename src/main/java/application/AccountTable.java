package application;

import domain.model.*;
import java.io.*;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Owner-thread account-table bookkeeping. The store owns durable transactions and rewards. */
final class AccountTable {
    private final TableAccountStore store;
    private final String sessionId;
    private final TableBalances balances;
    private final Map<String, Long> topUps = new LinkedHashMap<>();

    private AccountTable(TableAccountStore store, String sessionId, TableBalances balances,
            GameState hand) {
        this.store = store;
        this.sessionId = sessionId;
        this.balances = balances.seatedIn(hand);
    }

    static AccountTable open(TableAccountStore store, Map<String, String> accounts,
            GameState initial) {
        Set<String> selectedAccounts = Set.copyOf(accounts.values());
        Map<String, Long> openingBalancesByAccount = loadBalances(store, selectedAccounts);
        Map<String, Long> initialNetChanges = Map.of();
        TableBalances balances = new TableBalances(accounts, openingBalancesByAccount,
                initialNetChanges);
        balances.requireOpeningBalances();

        String sessionId = UUID.randomUUID().toString();
        return new AccountTable(store, sessionId, balances, initial);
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
        TableBalances recovered = balances.recovered(accountId, balance);
        return refreshWithBalances(paid, departed, recovered);
    }

    AccountTable refresh(GameState paid, Set<String> departed) {
        Set<String> seatedAccounts = balances.seatedAccountIds();
        Map<String, Long> loaded = loadBalances(store, seatedAccounts);
        TableBalances refreshed = balances.refreshed(loaded);
        return refreshWithBalances(paid, departed, refreshed);
    }

    private AccountTable refreshWithBalances(GameState paid, Set<String> departed,
            TableBalances refreshed) {
        Map<String, TableFunds> reservedFunds = displayedFunds(paid, departed, false);
        refreshed.requireReservedFunds(reservedFunds);
        AccountTable next = new AccountTable(store, sessionId, refreshed, paid);
        next.topUps.putAll(topUps);
        List<Player> nextRoster = next.previewRoster(paid, departed);
        next.requireCapacity(nextRoster);
        return next;
    }

    Map<String, Long> sessionNetChanges() { return balances.sessionNet(); }

    List<Player> openingRoster(GameState initial, Map<String, Long> buyIns) {
        balances.requireOpeningBuyIns(buyIns);
        Map<String, String> accountIdsByPlayer = profileIds();
        return TableRoster.opening(initial, accountIdsByPlayer, buyIns);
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
        Stream<Player> accountPlayers = findAccountPlayers(hand);
        return collectAccountFunds(accountPlayers, seats, stopped);
    }

    private Stream<Player> findAccountPlayers(GameState hand) {
        Map<String, String> bindings = profileIds();
        List<Player> players = hand.getPlayers();
        return players.stream().filter(player -> bindings.containsKey(player.getId()));
    }

    private Map<String, TableFunds> collectAccountFunds(Stream<Player> accountPlayers,
            TableRoster seats, boolean stopped) {
        Function<Player, TableFunds> seatFunds = player -> fundsForSeat(seats, player, stopped);
        return accountPlayers.collect(Collectors.toUnmodifiableMap(this::accountOf, seatFunds));
    }

    private String accountOf(Player player) { return profileIds().get(player.getId()); }

    private TableFunds fundsForSeat(TableRoster seats, Player player, boolean stopped) {
        String accountId = accountOf(player);
        if (stopped || seats.hasReleased(player)) {
            return balances.funds(accountId, 0, 0);
        }
        long fundingHeadroom = 0;
        if (seats.canFundNextHand()) {
            fundingHeadroom = nextHandCapacity(seats, player);
        }
        long reservedChips = seats.reservedChips(player);
        return balances.funds(accountId, reservedChips, fundingHeadroom);
    }

    private long nextHandCapacity(TableRoster seats, Player player) {
        List<Player> nextRoster = seats.preview();
        FundingCapacity funding = balances.capacity(nextRoster);
        return funding.maximumAddition(player.getId());
    }

    void addChips(GameState paid, Set<String> departed, String account, long chips) {
        Player player = playerForAccount(paid, account);
        String playerId = player.getId();
        if (departed.contains(playerId)) {
            throw new IllegalArgumentException("Choose an account that has not left.");
        }
        TableRoster seats = roster(paid, departed);
        TableFunds funds = fundsForSeat(seats, player, false);
        funds.requireTopUp(chips);
        long pendingTopUp = topUps.getOrDefault(playerId, 0L);
        long updatedTopUp = Math.addExact(pendingTopUp, chips);

        topUps.put(playerId, updatedTopUp);
    }

    private Player playerForAccount(GameState hand, String account) {
        Stream<Player> accountPlayers = findAccountPlayers(hand);
        Optional<Player> seat = accountPlayers.filter(player -> belongsToAccount(player, account))
                .findFirst();
        return seat.orElseThrow(() -> new IllegalArgumentException("Unknown account."));
    }

    private boolean belongsToAccount(Player player, String accountId) {
        String seatAccountId = accountOf(player);
        return accountId.equals(seatAccountId);
    }

    private void requireCapacity(List<Player> roster) {
        FundingCapacity funding = balances.capacity(roster);
        if (!funding.acceptsRoster()) {
            throw new IllegalArgumentException("Funding needs room for winnings and replacements.");
        }
    }

    List<Player> nextRoster(GameState paid, Set<String> departed) {
        TableRoster seats = roster(paid, departed);
        return seats.next();
    }

    boolean canContinue(GameState paid, Set<String> departed) {
        List<Player> nextRoster = previewRoster(paid, departed);
        if (!hasFundedLineup(nextRoster)) {
            return false;
        }
        FundingCapacity funding = balances.capacity(nextRoster);
        return funding.acceptsRoster();
    }

    private List<Player> previewRoster(GameState paid, Set<String> departed) {
        TableRoster seats = roster(paid, departed);
        return seats.preview();
    }

    private boolean hasFundedLineup(List<Player> roster) {
        List<Player> funded = roster.stream().filter(player -> player.getChipStack() > 0)
                .collect(Collectors.toList());
        if (funded.size() < 2) {
            return false;
        }
        return funded.stream().anyMatch(this::isHuman);
    }

    private boolean isHuman(Player player) {
        return player.getType() == PlayerType.HUMAN;
    }

    HandCompletion completion(GameState paid, Map<String, Long> openingStacks,
            Map<String, CompletedStatistics> statistics) {
        String handId = paid.getHandId();
        Map<String, HandCompletion.AccountChange> accountChanges =
                accountChanges(paid, openingStacks, statistics);
        Map<String, Long> botChanges = botChanges(paid, openingStacks);
        return new HandCompletion(sessionId, handId, accountChanges, botChanges);
    }

    private Map<String, HandCompletion.AccountChange> accountChanges(GameState paid,
            Map<String, Long> openingStacks, Map<String, CompletedStatistics> statistics) {
        Function<Player, HandCompletion.AccountChange> changeForPlayer = player -> {
            String playerId = player.getId();
            CompletedStatistics playerStats = statistics.get(playerId);
            return accountChange(player, openingStacks, playerStats);
        };
        Stream<Player> humans = paid.getPlayers().stream().filter(this::isHuman);
        return humans.collect(Collectors.toMap(this::accountOf, changeForPlayer));
    }

    private Map<String, Long> botChanges(GameState paid, Map<String, Long> openingStacks) {
        Function<Player, Long> netChangeForBot = player -> {
            HandCompletion.StackChange change = stackChange(player, openingStacks);
            return change.netChange();
        };
        Stream<Player> bots = paid.getPlayers().stream()
                .filter(player -> player.getType() == PlayerType.BOT);
        return bots.collect(Collectors.toMap(Player::getId, netChangeForBot));
    }

    private HandCompletion.StackChange stackChange(Player player, Map<String, Long> openingStacks) {
        String playerId = player.getId();
        long openingStack = openingStacks.get(playerId);
        long endingStack = player.getChipStack();
        return new HandCompletion.StackChange(openingStack, endingStack);
    }

    private HandCompletion.AccountChange accountChange(Player player,
            Map<String, Long> openingStacks, CompletedStatistics stats) {
        String accountId = accountOf(player);
        long balance = balances.balanceOf(accountId);
        HandCompletion.StackChange stack = stackChange(player, openingStacks);
        return new HandCompletion.AccountChange(accountId, balance, stack, stats);
    }

    AccountTable afterPayment(HandCompletion hand, Settlement paid) {
        TableBalances paidBalances = balances.afterPayment(hand);
        GameState paidState = paid.getState();
        return new AccountTable(store, sessionId, paidBalances, paidState);
    }

    void save(HandCompletion hand) {
        try {
            store.save(hand);
        } catch (IOException failure) {
            throw new UncheckedIOException("Account hand could not be saved.", failure);
        }
    }
}
