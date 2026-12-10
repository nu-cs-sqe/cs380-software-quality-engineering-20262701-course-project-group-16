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
        List<Player> players = initial.getPlayers().stream().map(player -> {
            long chips = player.getType() == PlayerType.HUMAN
                    ? buyIns.get(accounts.get(player.getId())) : BuyInLimits.DEFAULT;
            return player.withChipStack(chips);
        }).collect(Collectors.toUnmodifiableList());
        if (totalChips(players).isEmpty()) {
            throw new IllegalArgumentException("Funded table total exceeds the chip range.");
        }
        return players;
    }

    static OptionalLong totalChips(List<Player> players) {
        long total = 0;
        for (Player player : players) {
            if (player.getChipStack() > Long.MAX_VALUE - total) {
                return OptionalLong.empty();
            }
            total += player.getChipStack();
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
            return new Player(replacementId.apply(player.getId()), player.getSeat(),
                    PlayerType.BOT, BuyInLimits.DEFAULT);
        }
        return player.withChipStack(Math.addExact(player.getChipStack(), topUpFor(player)));
    }

    private boolean needsReplacement(Player player) {
        boolean bustedBot = player.getType() == PlayerType.BOT && player.getChipStack() == 0;
        return departed.contains(player.getId()) || bustedBot;
    }

    boolean hasReleased(Player player) {
        return hand.getPhase() == GamePhase.COMPLETION && departed.contains(player.getId());
    }

    boolean canFundNextHand() {
        return hand.getPhase() == GamePhase.COMPLETION;
    }

    long reservedChips(Player player) {
        long stackAndCommitments = Math.addExact(player.getChipStack(),
                hand.getCommittedChips(player.getSeat()));
        return Math.addExact(stackAndCommitments, topUpFor(player));
    }

    private long topUpFor(Player player) {
        return topUps.getOrDefault(player.getId(), 0L);
    }

    static Map<String, Long> startingStacks(GameState hand) {
        return hand.getPlayerStates().stream().collect(Collectors.toUnmodifiableMap(
                seat -> seat.getPlayer().getId(), TableRoster::startingStack));
    }

    private static long startingStack(PlayerState seat) {
        return Math.addExact(seat.getPlayer().getChipStack(), seat.getHandContribution());
    }
}
