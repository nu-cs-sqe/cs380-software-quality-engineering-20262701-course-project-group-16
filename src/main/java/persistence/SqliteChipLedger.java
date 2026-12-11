package persistence;

import application.ChipHistoryEntry;
import application.HandCompletion;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Hand identities and chip events written inside the caller's SQLite transaction. */
final class SqliteChipLedger {

    private static final String CREATE_SETTLED_HANDS = SqlSource.read("settlement/create-hands");
    private static final String CREATE_CHIP_HISTORY = SqlSource.read("settlement/create-history");
    private static final String ADD_RECEIPT = SqlSource.read("settlement/add-receipt");
    private static final String RECORD_HAND = SqlSource.read("settlement/record-hand");
    private static final String FIND_RECEIPT = SqlSource.read("settlement/find-receipt");
    private static final String RECORD_CHIP_CHANGE = SqlSource.read("settlement/record-change");
    private static final String READ_HAND_HISTORY = SqlSource.read("settlement/history");

    private final Connection connection;

    SqliteChipLedger(Connection connection) {
        this.connection = connection;
    }

    void createTables() throws SQLException {
        try (Statement schema = connection.createStatement()) {
            schema.executeUpdate(CREATE_SETTLED_HANDS);
            schema.executeUpdate(CREATE_CHIP_HISTORY);
        }
    }

    void upgradeReceipts() throws SQLException {
        try (Statement schema = connection.createStatement()) {
            schema.executeUpdate(ADD_RECEIPT);
        }
    }

    boolean recordHand(HandCompletion hand, Instant timestamp)
            throws SQLException, IOException {
        String receipt = HandReceipt.encode(hand);
        boolean recorded;
        try (PreparedStatement insert = connection.prepareStatement(RECORD_HAND)) {
            insert.setString(1, hand.getHandId());
            insert.setString(2, hand.getSessionId());
            insert.setString(3, timestamp.toString());
            insert.setString(4, receipt);
            recorded = insert.executeUpdate() == 1;
        }
        if (!recorded) {
            requireIdenticalRetry(hand.getHandId(), receipt);
        }
        return recorded;
    }

    private void requireIdenticalRetry(String handId, String receipt)
            throws SQLException, IOException {
        try (PreparedStatement query = connection.prepareStatement(FIND_RECEIPT)) {
            query.setString(1, handId);
            try (ResultSet row = query.executeQuery()) {
                boolean hasRecordedHand = row.next();
                boolean matchesRecordedReceipt = hasRecordedHand && receipt.equals(
                        SqliteProfileRepository.requiredText(row, "receipt"));
                if (!matchesRecordedReceipt) {
                    throw new IOException("Conflicting retry for completed hand: " + handId);
                }
            }
        }
    }

    void recordChange(String profileId, String handId, long change,
            long balance) throws SQLException {
        try (PreparedStatement insert = connection.prepareStatement(RECORD_CHIP_CHANGE)) {
            insert.setString(1, profileId);
            insert.setString(2, handId);
            insert.setString(3, ChipHistoryEntry.Type.HAND_SETTLEMENT.name());
            insert.setLong(4, change);
            insert.setLong(5, balance);
            insert.executeUpdate();
        }
    }

    List<ChipHistoryEntry> readHistory(String profileId)
            throws SQLException {
        List<ChipHistoryEntry> entries = new ArrayList<>();
        try (PreparedStatement query = connection.prepareStatement(READ_HAND_HISTORY)) {
            query.setString(1, profileId);
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) {
                    entries.add(readEntry(rows));
                }
            }
        }
        return entries;
    }

    private ChipHistoryEntry readEntry(ResultSet row) throws SQLException {
        String eventType = SqliteProfileRepository.requiredText(row, "event_type");
        if (!eventType.equals(ChipHistoryEntry.Type.HAND_SETTLEMENT.name())) {
            throw new SQLException("Invalid event type in hand history.");
        }
        String handId = SqliteProfileRepository.requiredText(row, "hand_id");
        String sessionId = SqliteProfileRepository.requiredText(row, "session_id");
        Instant settledAt = Instant.parse(SqliteProfileRepository.requiredText(
                row, "settled_at"));
        long handNetChange = row.getLong("chip_change");
        long balanceAfterHand = row.getLong("balance");
        long sessionNetAfterHand = row.getLong("session_net");
        ChipHistoryEntry.SettledHand hand =
                new ChipHistoryEntry.SettledHand(handId, sessionId, sessionNetAfterHand);
        return new ChipHistoryEntry(settledAt, handNetChange, balanceAfterHand, hand);
    }
}
