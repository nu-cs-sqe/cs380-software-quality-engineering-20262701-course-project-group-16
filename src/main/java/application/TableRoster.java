package application;

import domain.model.*;
import java.util.*;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/** Funded seats for the next hand. New bots receive separate virtual house funding. */
final class TableRoster {
    private final GameState hand;
    private final Set<String> departed;
    private final Map<String, Long> topUps;

    TableRoster(GameState hand, Set<String> departed, Map<String, Long> topUps) {
        this.hand = hand;
        this.departed = Set.copyOf(departed);
        this.topUps = Map.copyOf(topUps);
    }

    static List<Player> opening(GameState initial, Map<String, String> accounts,
            Map<String, Long> buyIns) {
        List<Player> roster = new ArrayList<>();
        for (Player player : initial.getPlayers()) {
            long buyIn = openingStack(player, accounts, buyIns);
            Player fundedPlayer = player.withChipStack(buyIn);
            roster.add(fundedPlayer);
        }
        List<Player> players = List.copyOf(roster);
        OptionalLong fundedTotal = totalChips(players);
        if (fundedTotal.isEmpty()) {
            throw new IllegalArgumentException("Funded table total exceeds the chip range.");
        }
        return players;
    }

    private static long openingStack(Player player, Map<String, String> accounts,
            Map<String, Long> buyIns) {
        if (player.getType() == PlayerType.HUMAN) {
            String accountId = accounts.get(player.getId());
            return buyIns.get(accountId);
        }
        return BuyInLimits.DEFAULT;
    }

    static OptionalLong totalChips(List<Player> players) {
        long total = 0;
        for (Player player : players) {
            long stack = player.getChipStack();
            long remainingCapacity = Long.MAX_VALUE - total;
            if (stack > remainingCapacity) {
                return OptionalLong.empty();
            }
            total += stack;
        }
        return OptionalLong.of(total);
    }

    List<Player> next() {
        return fundedRoster(previousId -> UUID.randomUUID().toString());
    }

    List<Player> preview() {
        return fundedRoster(UnaryOperator.identity());
    }

    private List<Player> fundedRoster(UnaryOperator<String> replacementId) {
        return hand.getPlayers().stream().map(player -> fundedSeat(player, replacementId))
                .collect(Collectors.toUnmodifiableList());
    }

    private Player fundedSeat(Player player, UnaryOperator<String> replacementId) {
        if (needsReplacement(player)) {
            String botId = replacementId.apply(player.getId());
            return new Player(botId, player.getSeat(), PlayerType.BOT, BuyInLimits.DEFAULT);
        }
        long stack = player.getChipStack();
        long topUp = topUpFor(player);
        long fundedStack = Math.addExact(stack, topUp);
        return player.withChipStack(fundedStack);
    }

    private boolean needsReplacement(Player player) {
        boolean bustedBot = player.getType() == PlayerType.BOT && player.getChipStack() == 0;
        boolean playerDeparted = departed.contains(player.getId());
        return playerDeparted || bustedBot;
    }

    boolean hasReleased(Player player) {
        if (!canFundNextHand()) {
            return false;
        }
        return departed.contains(player.getId());
    }

    boolean canFundNextHand() {
        return hand.getPhase() == GamePhase.COMPLETION;
    }

    long reservedChips(Player player) {
        long stack = player.getChipStack();
        int seat = player.getSeat();
        long committed = hand.getCommittedChips(seat);
        long chipsInCurrentHand = Math.addExact(stack, committed);
        long topUp = topUpFor(player);
        return Math.addExact(chipsInCurrentHand, topUp);
    }

    private long topUpFor(Player player) {
        return topUps.getOrDefault(player.getId(), 0L);
    }

    static Map<String, Long> startingStacks(GameState hand) {
        List<PlayerState> seats = hand.getPlayerStates();
        return seats.stream().collect(Collectors.toUnmodifiableMap(
                TableRoster::playerId, TableRoster::startingStack));
    }

    private static String playerId(PlayerState seat) {
        Player player = seat.getPlayer();
        return player.getId();
    }

    private static long startingStack(PlayerState seat) {
        Player player = seat.getPlayer();
        long stack = player.getChipStack();
        long committed = seat.getHandContribution();
        return Math.addExact(stack, committed);
    }
}
