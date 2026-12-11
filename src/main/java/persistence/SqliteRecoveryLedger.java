package persistence;

import application.ChipHistoryEntry;
import application.RecoveryClaim;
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

    private final Connection connection;

    SqliteRecoveryLedger(Connection connection) {
        this.connection = connection;
    }

    void createTable() throws SQLException {
        try (Statement schema = connection.createStatement()) {
            schema.executeUpdate(CREATE_CLAIMS);
            schema.executeUpdate(CREATE_DAY_INDEX);
        }
    }

    boolean wasClaimed(String profileId, String challengeId)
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

    long countClaims(String profileId, LocalDate date)
            throws SQLException {
        try (PreparedStatement query = connection.prepareStatement(COUNT_DAILY_CLAIMS)) {
            query.setString(1, profileId);
            query.setString(2, date.toString());
            try (ResultSet row = query.executeQuery()) {
                return row.getLong(1);
            }
        }
    }

    void recordClaim(RecoveryClaim claim, long reward, long balance) throws SQLException {
        try (PreparedStatement insert = connection.prepareStatement(RECORD_CLAIM)) {
            insert.setString(1, claim.getChallengeId());
            insert.setString(2, claim.getProfileId());
            insert.setString(3, claim.getDate().toString());
            insert.setString(4, claim.getTimestamp().toString());
            insert.setLong(5, reward);
            insert.setLong(6, balance);
            if (insert.executeUpdate() != 1) {
                throw new SQLException("Recovery claim could not be recorded.");
            }
        }
    }

    List<ChipHistoryEntry> readHistory(String profileId)
            throws SQLException {
        List<ChipHistoryEntry> entries = new ArrayList<>();
        try (PreparedStatement query = connection.prepareStatement(READ_RECOVERY_HISTORY)) {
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
        String timestamp = SqliteProfileRepository.requiredText(row, "claimed_at");
        Instant claimedAt = Instant.parse(timestamp);
        long reward = row.getLong("reward");
        long balanceAfterReward = row.getLong("balance");
        return new ChipHistoryEntry(claimedAt, reward, balanceAfterReward);
    }
}
