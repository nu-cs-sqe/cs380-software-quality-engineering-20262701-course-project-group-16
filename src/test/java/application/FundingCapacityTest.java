package application;

import domain.model.GameConfig;
import domain.model.GamePhase;
import domain.model.GameState;
import domain.model.Player;
import domain.model.PlayerType;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.*;

class FundingCapacityTest {
    @Tag("unit")
    @Test
    void rawFundingTotalsRejectOverflowWithoutWrapping() {
        List<Player> exact = roster(Long.MAX_VALUE - 5000);
        assertEquals(Long.MAX_VALUE, TableRoster.totalChips(exact).orElseThrow());
        List<Player> overflow = roster(Long.MAX_VALUE - 4999);
        assertTrue(TableRoster.totalChips(overflow).isEmpty());
    }

    @Tag("integration")
    @Test
    void overflowLeavesNoFundingCapacity() {
        List<Player> overflow = roster(Long.MAX_VALUE - 4999);
        FundingCapacity capacity = new TableBalances(Map.of("p0", "account"),
                Map.of("account", Long.MAX_VALUE), Map.of()).capacity(overflow);
        assertFalse(capacity.acceptsRoster());
        assertEquals(0, capacity.maximumAddition("p0"));
    }

    @Tag("integration")
    @Test
    void anUnfundedAccountCannotBuyAnUnpayablePotentialWin() {
        List<Player> roster = roster(0);
        FundingCapacity capacity = new TableBalances(Map.of("p0", "account"),
                Map.of("account", Long.MAX_VALUE), Map.of()).capacity(roster);
        assertTrue(capacity.acceptsRoster());
        assertEquals(0, capacity.maximumAddition("p0"));
    }

    @Tag("unit")
    @Test
    void openingRosterAcceptsTheExactChipLimitButRejectsOverflow() {
        GameState opening = FundedTableFixture.sixSeatOpening(GamePhase.SETUP);
        String player = opening.getPlayers().get(0).getId();
        Map<String, String> accounts = Map.of(player, "account");
        long botChips = (GameConfig.SEAT_COUNT - 1) * BuyInLimits.DEFAULT;
        long exact = Long.MAX_VALUE - botChips;

        List<Player> exactRoster = TableRoster.opening(opening, accounts, Map.of("account", exact));
        assertEquals(Long.MAX_VALUE, TableRoster.totalChips(exactRoster).orElseThrow());
        assertThrows(IllegalArgumentException.class,
                () -> TableRoster.opening(opening, accounts, Map.of("account", exact + 1)));
    }

    @Tag("integration")
    @Test
    void anotherAccountsOutsideFundsCanPreventFurtherDeposits() {
        List<Player> players = new ArrayList<>(roster(1000));
        players.set(1, new Player("p1", 1, PlayerType.HUMAN, 1000));
        players.set(2, new Player("p2", 2, PlayerType.BOT, 5000));
        Map<String, String> accounts = Map.of("p0", "first", "p1", "second");
        Map<String, Long> balances = Map.of("first", Long.MAX_VALUE - 12000, "second", 10000L);
        TableBalances table = new TableBalances(accounts, balances, Map.of());
        FundingCapacity capacity = table.capacity(players);
        assertFalse(capacity.acceptsRoster());
        assertEquals(0, capacity.maximumAddition("p1"));
    }

    @Tag("integration")
    @ParameterizedTest
    @CsvSource({"-1,0", "0,0", "1,1"})
    void anotherAccountsWinningsLimitBoundsTheNextDeposit(long headroom, long expected) {
        List<Player> players = new ArrayList<>(roster(1000));
        players.set(1, new Player("p1", 1, PlayerType.HUMAN, 1000));
        long total = TableRoster.totalChips(players).orElseThrow();
        long replacements = (GameConfig.SEAT_COUNT - 1) * BuyInLimits.DEFAULT;
        long firstOutside = Long.MAX_VALUE - total - replacements - headroom;
        Map<String, Long> balances = Map.of("first", firstOutside + 1000, "second", 10000L);
        TableBalances table = new TableBalances(Map.of("p0", "first", "p1", "second"),
                balances, Map.of());

        assertEquals(expected, table.capacity(players).maximumAddition("p1"));
    }

    private static List<Player> roster(long firstStack) {
        List<Player> players = new ArrayList<>();
        for (int seat = 0; seat < 6; seat++) {
            players.add(new Player("p" + seat, seat,
                    seat == 0 ? PlayerType.HUMAN : PlayerType.BOT,
                    seat == 0 ? firstStack : 1000));
        }
        return List.copyOf(players);
    }
}
