package application;

import domain.model.PlayStats;
import java.util.Collections;
import java.util.List;
import java.util.OptionalDouble;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

@Tag("integration")
class StatisticsViewTest {
    @Test
    void emptyStatisticsRetainThePublishedColumnOrderAndOneAbsentRatePerMetric() {
        List<String> expectedColumns = List.of("vpip", "pfr", "gap", "threeBet",
                "af", "afq", "cBet", "foldCBet", "wtsd", "wsd");
        StatisticsView emptyStatistics = new StatisticsView(new PlayStats());

        assertEquals(expectedColumns, StatisticsView.METRICS);
        assertEquals(Collections.nCopies(expectedColumns.size(), OptionalDouble.empty()),
                emptyStatistics.getRates());
    }
}
