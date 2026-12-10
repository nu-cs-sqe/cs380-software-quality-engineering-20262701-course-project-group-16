package application;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.*;

@Tag("unit")
class TableFundsTest {
    @ParameterizedTest
    @CsvSource({
        "0,0,400,0,true,false", "399,0,400,0,true,false",
        "400,0,400,400,false,true", "401,0,400,401,false,true",
        "399,200,200,0,false,false", "400,200,200,200,false,false",
        "400,399,1,1,false,false", "401,399,1,2,false,false",
        "10000,3000,1,7000,false,false", "1,1,399,0,false,false"
    })
    void fundingChoicesRespectTheMinimumAndAvailableBalance(long balance, long stack,
            long minimum, long maximum, boolean recovery, boolean topUp) {
        TableFunds funds = new TableFunds(balance, stack, 0);
        assertEquals(minimum, funds.getMinimumTopUp());
        assertEquals(maximum, funds.getMaximumTopUp());
        assertEquals(recovery, funds.needsRecovery());
        assertEquals(topUp, funds.needsTopUp());
    }

    @Test
    void recommendsTopUpOnlyWhenAnEmptyStackCanReachTheMinimum() {
        assertFalse(new TableFunds(500, 0, 0, 399).needsTopUp());
        assertTrue(new TableFunds(500, 0, 0, 400).needsTopUp());
    }

    @Test
    void largeAccountBalancesHaveNoFixedFundingCap() {
        TableFunds funds = new TableFunds(Long.MAX_VALUE, 0, 0);
        assertEquals(Long.MAX_VALUE, funds.getMaximumTopUp());
        assertEquals(400, funds.getMinimumTopUp());
    }

    @Test
    void tableFundingBoundariesRejectNegativeOrUnreservedAmounts() {
        assertThrows(IllegalArgumentException.class, () -> new TableFunds(-1, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new TableFunds(1, -1, 0));
        assertThrows(IllegalArgumentException.class, () -> new TableFunds(1, 2, 0));
        assertTrue(new TableFunds(0, 0, 0).needsRecovery());
        assertFalse(new TableFunds(0, 0, 0).needsTopUp());
        assertFalse(new TableFunds(1, 1, 0).needsRecovery());
        assertFalse(new TableFunds(1, 1, 0).needsTopUp());
        assertFalse(new TableFunds(1, 0, 0).needsTopUp());
        assertTrue(new TableFunds(1, 0, 0).needsRecovery());
    }

    @Test
    void bustedBalancesBelowTheMinimumRequireRecovery() {
        assertTrue(new TableFunds(399, 0, 0).needsRecovery());
        assertFalse(new TableFunds(399, 0, 0).needsTopUp());
        assertFalse(new TableFunds(400, 0, 0).needsRecovery());
        assertTrue(new TableFunds(400, 0, 0).needsTopUp());
        assertFalse(new TableFunds(399, 399, 0).needsRecovery());
    }

    @Test
    void suppliedFundingLimitsCannotExceedAvailableFunds() {
        assertThrows(IllegalArgumentException.class, () -> new TableFunds(10000, 1000, 0, -1));
        assertThrows(IllegalArgumentException.class, () -> new TableFunds(10000, 1000, 0, 9001));
        TableFunds limited = new TableFunds(10000, 1000, 0, 2000);
        assertEquals(2000, limited.getMaximumTopUp());
        assertEquals(1, limited.getMinimumTopUp());
        assertEquals(0, new TableFunds(500, 0, 0, 399).getMaximumTopUp());
    }

    @Test
    void reservedChipsAboveTheBalanceAreRejectedBeforeTheFundingLimit() {
        IllegalArgumentException rejected = assertThrows(IllegalArgumentException.class,
                () -> new TableFunds(1000, 1001, 0, 0));
        assertEquals("Table chips must fit within the account balance.", rejected.getMessage());
    }
}
