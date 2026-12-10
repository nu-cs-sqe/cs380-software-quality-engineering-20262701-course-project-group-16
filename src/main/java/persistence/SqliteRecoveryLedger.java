package persistence;

import application.ChipHistoryEntry;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Successful recovery claims and their history, written inside the caller's transaction. */
final class SqliteRecoveryLedger {

    private static final String CREATE_CLAIMS = SqlSource.read("recovery/create-claims");
    private static final String CREATE_DAY_INDEX = SqlSource.read("recovery/create-day-index");
    private static final String FIND_CLAIM_OWNER = SqlSource.read("recovery/claim-owner");
    private static final String COUNT_DAILY_CLAIMS = SqlSource.read("recovery/daily-count");
    private static final String RECORD_CLAIM = SqlSource.read("recovery/record-claim");
    private static final String READ_RECOVERY_HISTORY = SqlSource.read("recovery/history");

    private SqliteRecoveryLedger() { }

    static void createTable(Connection connection) throws SQLException {
        try (Statement schema = connection.createStatement()) {
            schema.executeUpdate(CREATE_CLAIMS);
            schema.executeUpdate(CREATE_DAY_INDEX);
        }
    }

    static boolean wasClaimed(Connection connection, String profileId, String challengeId)
            throws SQLException, IOException {
        try (PreparedStatement query = connection.prepareStatement(FIND_CLAIM_OWNER)) {
            query.setString(1, challengeId);
            try (ResultSet row = query.executeQuery()) {
                if (!row.next()) {
                    return false;
                }
                if (!profileId.equals(SqliteProfileRepository.requiredText(row, "profile_id"))) {
                    throw new IOException("The challenge was claimed by another account.");
                }
                return true;
            }
        }
    }

    static long countClaims(Connection connection, String profileId, LocalDate date)
            throws SQLException {
        try (PreparedStatement query = connection.prepareStatement(COUNT_DAILY_CLAIMS)) {
            query.setString(1, profileId);
            query.setString(2, date.toString());
            try (ResultSet row = query.executeQuery()) {
                return row.getLong(1);
            }
        }
    }

    static void recordClaim(Connection connection, String profileId, String challengeId,
            LocalDate date, Instant timestamp, long reward, long balance) throws SQLException {
        try (PreparedStatement insert = connection.prepareStatement(RECORD_CLAIM)) {
            insert.setString(1, challengeId);
            insert.setString(2, profileId);
            insert.setString(3, date.toString());
            insert.setString(4, timestamp.toString());
            insert.setLong(5, reward);
            insert.setLong(6, balance);
            if (insert.executeUpdate() != 1) {
                throw new SQLException("Recovery claim could not be recorded.");
            }
        }
    }

    static List<ChipHistoryEntry> readHistory(Connection connection, String profileId)
            throws SQLException {
        List<ChipHistoryEntry> entries = new ArrayList<>();
        try (PreparedStatement query = connection.prepareStatement(READ_RECOVERY_HISTORY)) {
            query.setString(1, profileId);
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) {
                    Instant time = Instant.parse(
                            SqliteProfileRepository.requiredText(rows, "claimed_at"));
                    long reward = rows.getLong("reward");
                    long balance = rows.getLong("balance");
                    entries.add(new ChipHistoryEntry(time, reward, balance));
                }
            }
        }
        return entries;
    }
}
