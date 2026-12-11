package application;

import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

@Tag("unit")
class DecisionBudgetTest {
    @Test
    void oneNanosecondIsTheSmallestAcceptedBudget() {
        AtomicLong clock = new AtomicLong(10);
        for (long invalid : new long[] {-1, 0}) {
            assertThrows(IllegalArgumentException.class,
                    () -> new DecisionBudget(clock::get, invalid));
        }

        BooleanSupplier expired = new DecisionBudget(clock::get, 1).startTimer();
        assertFalse(expired.getAsBoolean());
        clock.incrementAndGet();
        assertTrue(expired.getAsBoolean());
    }
}
