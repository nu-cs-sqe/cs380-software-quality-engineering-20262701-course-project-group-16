package persistence;

import application.AuthenticatedProfile;
import application.ChipHistoryEntry;
import application.HandCompletion;
import application.HandCompletionFixture;
import application.PasswordHasher;
import application.ProfileOverview;
import application.ProfileService;
import application.RecoveryClaim;
import application.RecoveryOutcome;
import domain.model.CompletedStatistics;
import domain.model.PasswordHash;
import domain.model.PlayStats;
import domain.model.PlayerProfile;
import domain.model.Statistic;
import domain.model.StoredProfile;
import java.io.IOException;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import security.Pbkdf2PasswordHasher;

import static domain.model.HandParticipation.NO_FLOP;
import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
class SqliteHandSettlementTest {
    private static final Instant PAID_AT = Instant.parse("2026-11-19T18:00:00Z");
    @TempDir Path directory;

    @Test
    void settlesMultipleProfilesOnceAndPreservesSessionHistoryAcrossReopen() throws IOException {
        SqliteProfileRepository repository = repository();
        repository.save(List.of(profile("winner", 2_000), profile("loser", 2_000)));
        HandCompletion first = hand("hand-1", "session-a", 20, -20);
        repository.save(first);
        repository.save(first);
        repository.save(hand("hand-2", "session-a", 2_020, 1_980, -10, 10));
        repository.save(hand("hand-3", "session-b", 2_010, 1_990, 0, 0));

        SqliteProfileRepository reopened = repository();
        assertProfile(reopened, "winner", 2_010, 3);
        assertProfile(reopened, "loser", 1_990, 3);
        List<ChipHistoryEntry> history = reopened.loadChipHistory("winner");
        assertEquals(3, history.size());
        assertEquals(List.of("hand-3", "hand-2", "hand-1"),
                history.stream().map(entry -> entry.getHandId().orElseThrow())
                        .collect(java.util.stream.Collectors.toList()));
        ChipHistoryEntry firstEntry = history.get(2);
        assertEquals("session-a", firstEntry.getSessionId().orElseThrow());
        assertEquals(PAID_AT, firstEntry.getTimestamp());
        assertEquals(ChipHistoryEntry.Type.HAND_SETTLEMENT, firstEntry.getType());
        assertEquals(20, firstEntry.getChange());
        assertEquals(2_020, firstEntry.getBalance());
        assertEquals(10, history.get(1).getSessionNet().orElseThrow());
        assertEquals(-10, history.get(1).getChange());
        assertEquals(0, history.get(0).getSessionNet().orElseThrow());
        assertEquals(-10, reopened.loadChipHistory("loser").get(1).getSessionNet().orElseThrow());
        assertTrue(reopened.loadChipHistory("other").isEmpty());
        assertThrows(UnsupportedOperationException.class, history::clear);
    }

    @Test
    void registeringWhileAnotherRepositorySettlesPreservesThePaidHand()
            throws IOException, GeneralSecurityException {
        SqliteProfileRepository registration = repository();
        registration.save(List.of(profile("winner", 2_000), profile("loser", 2_000)));
        HandCompletion paid = hand("registration-race", "session", 150, -150);
        ProfileService profiles = new ProfileService(registration, settlingHasher(paid),
                () -> "new");
        char[] password = "PokerPlayer123".toCharArray();

        profiles.create("New player", password);
        repository().save(paid);

        SqliteProfileRepository reopened = repository();
        assertProfile(reopened, "winner", 2_150, 1);
        assertProfile(reopened, "loser", 1_850, 1);
        assertProfile(reopened, "new", 2_000, 0);
        List<ChipHistoryEntry> history = reopened.loadChipHistory("winner");
        assertEquals(1, history.size());
        assertEquals(2_150, history.get(0).getBalance());
        assertEquals("New player", new ProfileService(reopened)
                .authenticate("new", password).orElseThrow().getDisplayName());
    }

    @Test
    void anIgnoredProfileUpdateRollsBackTheFundedPayment() throws IOException, SQLException {
        SqliteProfileRepository repository = repository();
        repository.save(List.of(profile("winner", 2_000), profile("second", 2_000)));
        executeFixture(SqlFixture.IGNORE_SECOND_UPDATE);
        String handId = "ignored-profile-update";
        CompletedStatistics stats = completed(handId);
        HandCompletion.AccountChange winner =
                HandCompletionFixture.change("winner", 2_000, 50, stats);
        HandCompletion.AccountChange second =
                HandCompletionFixture.change("second", 2_000, -50, stats);
        Map<String, HandCompletion.AccountChange> changes =
                Map.of("winner", winner, "second", second);
        HandCompletion paid = HandCompletionFixture.hand(handId, "session", changes);

        IOException failure = assertThrows(IOException.class, () -> repository.save(paid));

        assertEquals("Could not store profile: second", failure.getMessage());
        SqliteProfileRepository rolledBack = repository();
        CompletedStatistics original = new CompletedStatistics();
        assertAccount(rolledBack, "winner", 2_000, original);
        assertAccount(rolledBack, "second", 2_000, original);
        assertTrue(rolledBack.loadChipHistory("winner").isEmpty());
        assertTrue(rolledBack.loadChipHistory("second").isEmpty());
        assertEquals(0L, countReceipts(handId));

        executeFixture(SqlFixture.DROP_IGNORE_SECOND_UPDATE);
        rolledBack.save(paid);
        repository().save(paid);

        SqliteProfileRepository reopened = repository();
        assertEquals(1L, countReceipts(handId));
        assertAccount(reopened, "winner", 2_050, stats);
        assertAccount(reopened, "second", 1_950, stats);
        assertPayment(reopened.loadChipHistory("winner"), handId, 50, 2_050);
        assertPayment(reopened.loadChipHistory("second"), handId, -50, 1_950);
    }

    private long countReceipts(String handId) throws SQLException {
        String url = "jdbc:sqlite:" + directory.resolve("profiles.db");
        try (Connection connection = DriverManager.getConnection(url);
                PreparedStatement receipts = connection.prepareStatement(SqlFixture.COUNT_HAND)) {
            receipts.setString(1, handId);
            try (ResultSet result = receipts.executeQuery()) {
                assertTrue(result.next());
                return result.getLong("count");
            }
        }
    }

    private static void assertAccount(SqliteProfileRepository repository, String id,
            long balance, CompletedStatistics expected) throws IOException {
        StoredProfile account = storedProfile(repository, id);
        CompletedStatistics actual = account.getStatistics();
        assertEquals(balance, account.getChipBalance());
        assertEquals(expected.getCounts(), actual.getCounts());
        assertEquals(expected.getCompletedHandIds(), actual.getCompletedHandIds());
    }

    private static void assertPayment(List<ChipHistoryEntry> history, String handId,
            long change, long balance) {
        assertEquals(1, history.size());
        ChipHistoryEntry payment = history.get(0);
        assertEquals(ChipHistoryEntry.Type.HAND_SETTLEMENT, payment.getType());
        assertEquals(handId, payment.getHandId().orElseThrow());
        assertEquals(change, payment.getChange());
        assertEquals(balance, payment.getBalance());
    }

    @Test
    void recoveryLedgerDistinguishesNewOwnAndForeignClaims() throws IOException {
        SqliteProfileRepository repository = repository();
        repository.save(List.of(profile("winner", 100), profile("loser", 100)));
        String challenge = "fixed-recovery";
        ZonedDateTime claimedAt = PAID_AT.atZone(ZoneOffset.UTC);
        RecoveryClaim winner = new RecoveryClaim("winner", challenge, claimedAt);
        RecoveryClaim loser = new RecoveryClaim("loser", challenge, claimedAt);

        assertEquals(RecoveryOutcome.AWARDED,
                repository.grantRecovery(winner));
        assertEquals(RecoveryOutcome.ALREADY_AWARDED,
                repository.grantRecovery(winner));
        assertThrows(IOException.class,
                () -> repository.grantRecovery(loser));
        assertEquals(300L, repository.getBalances(java.util.Set.of("winner")).get("winner"));
        assertEquals(100L, repository.getBalances(java.util.Set.of("loser")).get("loser"));
        assertEquals(1, repository.loadChipHistory("winner").size());
        assertTrue(repository.loadChipHistory("loser").isEmpty());
    }

    @Test
    void failedHistoryWriteRollsBackAllAccountsAndHandMarker() throws IOException, SQLException {
        SqliteProfileRepository repository = repository();
        repository.save(List.of(profile("winner", 2_000), profile("loser", 2_000)));
        executeFixture(SqlFixture.REJECT_HISTORY);
        HandCompletion hand = hand("rollback", "session", 50, -50);
        assertThrows(IOException.class, () -> repository.save(hand));
        assertProfile(repository, "winner", 2_000, 0);
        assertProfile(repository, "loser", 2_000, 0);
        assertTrue(repository.loadChipHistory("winner").isEmpty());
        assertTrue(repository.loadChipHistory("loser").isEmpty());
        executeFixture(SqlFixture.DROP_REJECT_HISTORY);
        repository.save(hand);
        repository.save(hand);
        assertProfile(repository, "winner", 2_050, 1);
        assertProfile(repository, "loser", 1_950, 1);
        assertEquals(1, repository.loadChipHistory("winner").size());
    }

    @Test
    void rejectsUnknownAccountOverdrawOverflowAndLegacyDuplicate() throws IOException {
        SqliteProfileRepository repository = repository();
        StoredProfile winner = profile("winner", Long.MAX_VALUE);
        StoredProfile loser = profile("loser", 20);
        repository.save(List.of(new StoredProfile(winner.getProfile(), winner.getPasswordHash(),
                completed("legacy"), winner.getChipBalance()), loser));
        assertThrows(IOException.class,
                () -> repository.save(hand("under", "s", Long.MAX_VALUE, 20, 0, -21)));
        assertThrows(ArithmeticException.class,
                () -> hand("overflow", "s", Long.MAX_VALUE, 20, 1, 0));
        assertThrows(IOException.class,
                () -> repository.save(hand("legacy", "s", Long.MAX_VALUE, 20, 0, -1)));
        HandCompletion unknown = HandCompletionFixture.hand("unknown", "s",
                Map.of("other", HandCompletionFixture.change("other", 0, 1, completed("unknown"))));
        IOException missing = assertThrows(IOException.class, () -> repository.save(unknown));
        assertEquals("The settlement profile does not exist: other", missing.getMessage());
        assertProfile(repository, "winner", Long.MAX_VALUE, 1);
        assertProfile(repository, "loser", 20, 0);
        assertTrue(repository.loadChipHistory("winner").isEmpty());
        repository.save(hand("exact", "s", Long.MAX_VALUE, 20, 0, -20));
        assertProfile(repository, "loser", 0, 1);
    }

    @Test
    void upgradesVersionOneAccountsWithoutRegrantingOrInventingHistory()
            throws IOException, SQLException {
        SqliteProfileRepository repository = repository();
        repository.save(List.of(profile("winner", 42), profile("loser", 0)));
        executeFixture(SqlFixture.DROP_CHIP_HISTORY);
        executeFixture(SqlFixture.DROP_SETTLED_HANDS);
        executeFixture(SqlFixture.DROP_RECOVERY_CLAIMS);
        executeFixture(SqlFixture.SCHEMA_V1);
        SqliteProfileRepository upgraded = repository();
        assertProfile(upgraded, "winner", 42, 0);
        assertProfile(upgraded, "loser", 0, 0);
        assertTrue(upgraded.loadChipHistory("winner").isEmpty());
        upgraded.save(hand("new", "s", 42, 0, -5, 5));
        assertProfile(repository(), "winner", 37, 1);
        assertProfile(repository(), "loser", 5, 1);
    }

    @Test
    void upgradesExistingHistoryAndRejectsRetryWithoutAnOriginalReceipt()
            throws IOException, SQLException {
        SqliteProfileRepository repository = repository();
        repository.save(List.of(profile("winner", 2_000), profile("loser", 2_000)));
        HandCompletion original = hand("previous", "s", 10, -10);
        repository.save(original);
        executeFixture(SqlFixture.DROP_RECEIPT);
        executeFixture(SqlFixture.DROP_RECOVERY_CLAIMS);
        executeFixture(SqlFixture.SCHEMA_V2);
        assertEquals(1, repository().loadChipHistory("winner").size());
        assertThrows(IOException.class, () -> repository().save(original));
        repository().save(hand("next", "s", 2_010, 1_990, 5, -5));
        assertProfile(repository(), "winner", 2_015, 2);
        ChipHistoryEntry latest = repository().loadChipHistory("winner").get(0);
        assertEquals(15, latest.getSessionNet().orElseThrow());
    }

    @Test
    void authenticatedOverviewUsesOnlyThatAccountsHistory()
            throws IOException, GeneralSecurityException {
        SqliteProfileRepository repository = repository();
        ProfileService service = new ProfileService(repository);
        String password = "PokerPlayer123";
        String firstId = service.create("First", password.toCharArray()).getProfileId();
        String secondId = service.create("Second", password.toCharArray()).getProfileId();
        AuthenticatedProfile first = service.login(firstId, password.toCharArray()).orElseThrow();
        AuthenticatedProfile second = service.login(secondId, password.toCharArray()).orElseThrow();
        CompletedStatistics stats = completed("paid");
        repository.save(HandCompletionFixture.hand("paid", "session",
                Map.of(firstId, HandCompletionFixture.change(firstId, 2_000, -25, stats))));
        ProfileOverview overview = service.getOverview(first);
        assertEquals(1_975, overview.getBalance());
        assertEquals(-25, overview.getHistory().get(0).getChange());
        assertThrows(UnsupportedOperationException.class, () -> overview.getHistory().clear());
        assertEquals(2_000, service.getOverview(second).getBalance());
        assertTrue(service.getOverview(second).getHistory().isEmpty());
        ProfileService other = new ProfileService(repository);
        assertThrows(IllegalArgumentException.class, () -> other.getOverview(first));
    }

    @Test
    void malformedSavedEventIsAStorageError() throws IOException, SQLException {
        SqliteProfileRepository repository = repository();
        repository.save(List.of(profile("winner", 2_000), profile("loser", 2_000)));
        repository.save(hand("paid", "session", 10, -10));
        executeFixture(SqlFixture.CORRUPT_SETTLED_TIME);
        assertThrows(IOException.class, () -> repository.loadChipHistory("winner"));
        assertProfile(repository, "winner", 2_010, 1);
    }

    @Test
    void historyMergesRewardsByTimestampAndRejectsWrongEventKind()
            throws IOException, SQLException {
        SqliteProfileRepository repository = repository();
        repository.save(List.of(profile("winner", 200), profile("loser", 400)));
        repository.save(hand("paid", "s", 200, 400, 10, -10));
        Instant rewardTime = PAID_AT.plusSeconds(1);
        RecoveryClaim claim = new RecoveryClaim("winner", "challenge",
                rewardTime.atZone(ZoneOffset.UTC));
        assertEquals(RecoveryOutcome.AWARDED, repository.grantRecovery(claim));
        List<ChipHistoryEntry> history = repository.loadChipHistory("winner");
        assertEquals(ChipHistoryEntry.Type.RECOVERY_REWARD, history.get(0).getType());
        assertEquals(ChipHistoryEntry.Type.HAND_SETTLEMENT, history.get(1).getType());
        assertEquals(10, history.get(1).getSessionNet().orElseThrow());
        executeFixture(SqlFixture.CORRUPT_EVENT_TYPE);
        assertThrows(IOException.class, () -> repository.loadChipHistory("winner"));
        assertProfile(repository, "winner", 410, 1);
    }

    @Test
    void historyKeepsHandBeforeRecoveryAtTheSameTimestamp() throws IOException {
        SqliteProfileRepository repository = repository();
        repository.save(List.of(profile("winner", 200), profile("loser", 400)));
        repository.save(hand("paid", "s", 200, 400, 10, -10));
        RecoveryClaim claim = new RecoveryClaim("winner", "challenge",
                PAID_AT.atZone(ZoneOffset.UTC));
        RecoveryOutcome outcome = repository.grantRecovery(claim);

        assertEquals(RecoveryOutcome.AWARDED, outcome);
        List<ChipHistoryEntry> history = repository.loadChipHistory("winner");
        assertEquals(2, history.size());
        assertEquals(PAID_AT, history.get(0).getTimestamp());
        assertEquals(PAID_AT, history.get(1).getTimestamp());
        assertEquals(ChipHistoryEntry.Type.HAND_SETTLEMENT, history.get(0).getType());
        assertEquals(ChipHistoryEntry.Type.RECOVERY_REWARD, history.get(1).getType());
    }

    @Test
    void rollsBackWhenAnAccountWouldBeRemovedFromItsNewHistory()
            throws IOException, SQLException {
        SqliteProfileRepository repository = repository();
        repository.save(List.of(profile("winner", 2_000), profile("loser", 2_000)));
        executeFixture(SqlFixture.ORPHAN_HISTORY);
        assertThrows(IOException.class, () -> repository.save(hand("paid", "s", 10, -10)));
        assertProfile(repository, "winner", 2_000, 0);
        assertProfile(repository, "loser", 2_000, 0);
        assertTrue(repository.loadChipHistory("winner").isEmpty());
    }

    @Test
    void refusesToPayIfTheDatabaseDoesNotRecordTheHand()
            throws IOException, SQLException {
        SqliteProfileRepository repository = repository();
        repository.save(List.of(profile("winner", 2_000), profile("loser", 2_000)));
        executeFixture(SqlFixture.SKIP_RECEIPT);
        IOException failure = assertThrows(IOException.class,
                () -> repository.save(hand("paid", "s", 10, -10)));
        assertEquals("Conflicting retry for completed hand: paid", failure.getMessage());
        assertProfile(repository, "winner", 2_000, 0);
        assertProfile(repository, "loser", 2_000, 0);
    }

    private PasswordHasher settlingHasher(HandCompletion paid) {
        return new PasswordHasher() {
            private final PasswordHasher delegate = new Pbkdf2PasswordHasher();

            @Override
            public PasswordHash hash(char[] password) throws GeneralSecurityException {
                assertDoesNotThrow(() -> repository().save(paid));
                return delegate.hash(password);
            }

            @Override
            public boolean matches(char[] password, PasswordHash credential)
                    throws GeneralSecurityException {
                return delegate.matches(password, credential);
            }
        };
    }

    private SqliteProfileRepository repository() {
        return new SqliteProfileRepository(directory, Clock.fixed(PAID_AT, ZoneOffset.UTC));
    }

    private void executeFixture(String sql) throws SQLException {
        try (Connection connection =
                     DriverManager.getConnection("jdbc:sqlite:" + directory.resolve("profiles.db"));
                Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private static HandCompletion hand(String handId, String sessionId,
            long win, long loss) {
        return hand(handId, sessionId, 2_000, 2_000, win, loss);
    }

    private static HandCompletion hand(String handId, String sessionId, long winner,
            long loser, long win, long loss) {
        CompletedStatistics stats = completed(handId);
        return HandCompletionFixture.hand(handId, sessionId,
                Map.of("winner", HandCompletionFixture.change("winner", winner, win, stats),
                        "loser", HandCompletionFixture.change("loser", loser, loss, stats)));
    }

    private static CompletedStatistics completed(String handId) {
        PlayStats stats = new PlayStats();
        stats.beginHand(handId, true);
        stats.completeHand(handId, NO_FLOP, 0, 0);
        return stats.completedSnapshot();
    }

    private static StoredProfile profile(String id, long balance) {
        PasswordHash hash = new PasswordHash("AAECAwQFBgcICQoLDA0ODw==",
                "7xdxRO7JQgy8EJPSqLNEqSvFBtDU7JwCjdGfgyTYweY=");
        return new StoredProfile(new PlayerProfile(id, id), hash, new CompletedStatistics(),
                balance);
    }

    private static void assertProfile(SqliteProfileRepository repository, String id,
            long balance, long hands) throws IOException {
        StoredProfile profile = storedProfile(repository, id);
        assertEquals(balance, profile.getChipBalance());
        assertEquals(hands, profile.getStatistics().getCounts().get(Statistic.HANDS));
    }

    private static StoredProfile storedProfile(SqliteProfileRepository repository, String id)
            throws IOException {
        return repository.load().stream()
                .filter(stored -> stored.getProfile().getProfileId().equals(id))
                .findFirst().orElseThrow();
    }
}
