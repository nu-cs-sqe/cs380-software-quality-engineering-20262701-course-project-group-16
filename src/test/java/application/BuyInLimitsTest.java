package application;

import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.*;

class BuyInLimitsTest {
    @Tag("unit")
    @ParameterizedTest
    @CsvSource({"400,400", "401,401", "999,999", "1000,1000", "1001,1000"})
    void defaultChoiceUsesAvailableFundsUpToOneThousand(long balance, long expected) {
        assertEquals(expected, BuyInLimits.defaultAmount(balance));
    }

    @Tag("unit")
    @Test
    void underfundedDefaultsAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> BuyInLimits.defaultAmount(399));
    }

    @Tag("unit")
    @ParameterizedTest
    @CsvSource({"-1,2000", "0,2000", "399,2000", "400,399", "2001,2000"})
    void invalidInitialChoicesAreRejected(long amount, long balance) {
        assertThrows(IllegalArgumentException.class,
                () -> BuyInLimits.requireAmount(amount, balance));
    }

    @Tag("integration")
    @Test
    void openingCountsBotStacksAndLeavesRoomForWinningsAndReplacements() {
        long botStacks = 5 * BuyInLimits.DEFAULT;
        long lastSafe = Long.MAX_VALUE - botStacks - botStacks;
        Map<String, Long> choices = Map.of("A", 500L);
        assertDoesNotThrow(() -> BuyInLimits.requireOpening(choices, Map.of("A", lastSafe)));
        assertThrows(IllegalArgumentException.class,
                () -> BuyInLimits.requireOpening(choices, Map.of("A", lastSafe + 1)));
        Map<String, Long> oversized = Map.of("A", Long.MAX_VALUE);
        assertThrows(IllegalArgumentException.class,
                () -> BuyInLimits.requireOpening(oversized, oversized));
        assertThrows(IllegalArgumentException.class,
                () -> BuyInLimits.requireOpening(choices, Map.of("B", 500L)));
    }

    @Tag("unit")
    @Test
    void choicesAboveTwoThousandHaveNoFixedCap() {
        assertDoesNotThrow(() -> BuyInLimits.requireAmount(400, 400));
        assertDoesNotThrow(() -> BuyInLimits.requireAmount(401, 401));
        assertDoesNotThrow(() -> BuyInLimits.requireAmount(2001, 2001));
        assertDoesNotThrow(() -> BuyInLimits.requireAmount(Long.MAX_VALUE, Long.MAX_VALUE));
        assertEquals(1000, BuyInLimits.defaultAmount(Long.MAX_VALUE));
    }
}
