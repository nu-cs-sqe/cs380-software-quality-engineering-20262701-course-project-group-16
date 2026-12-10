package persistence;

import application.ChipHistoryEntry;
import application.HandCompletion;
import application.HandCompletionFixture;
import application.PasswordHasher;
import application.ProfileService;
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
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import security.Pbkdf2PasswordHasher;
import static org.junit.jupiter.api.Assertions.*;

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
    void legacyStatisticsUpdateOnlyCountersAndSkipAnAlreadyRecordedHand()
            throws IOException, SQLException {
        SqliteProfileRepository repository = repository();
        repository.save(List.of(profile("winner", 2_150), profile("loser", 1_850)));
        execute("CREATE TRIGGER protect_balance BEFORE UPDATE OF chip_balance ON profiles "
                + "BEGIN SELECT RAISE(ABORT, 'statistics must not write balances'); END");
        Map<String, CompletedStatistics> completedHands = Map.of(
                "winner", completed("legacy-hand"), "loser", completed("legacy-hand"));
        repository.mergeCompletedHands(completedHands);

        execute("CREATE TRIGGER protect_retry BEFORE UPDATE ON profiles "
                + "BEGIN SELECT RAISE(ABORT, 'a repeated hand must not write'); END");
        repository.mergeCompletedHands(completedHands);
        assertProfile(repository(), "winner", 2_150, 1);
        assertProfile(repository(), "loser", 1_850, 1);
    }

    @Test
    void legacyStatisticsRollBackWhenAnAccountUpdateIsIgnored() throws IOException, SQLException {
        SqliteProfileRepository repository = repository();
        repository.save(List.of(profile("first", 2_000), profile("second", 2_000)));
        execute("CREATE TRIGGER ignore_second BEFORE UPDATE OF completed_statistics ON profiles "
                + "WHEN OLD.id = 'second' BEGIN SELECT RAISE(IGNORE); END");
        Map<String, CompletedStatistics> completedHands = new java.util.LinkedHashMap<>();
        completedHands.put("first", completed("legacy-hand"));
        completedHands.put("second", completed("legacy-hand"));

        IOException failure = assertThrows(IOException.class,
                () -> repository.mergeCompletedHands(completedHands));
        assertEquals("Could not record completed statistics for: second", failure.getMessage());
        assertProfile(repository(), "first", 2_000, 0);
        assertProfile(repository(), "second", 2_000, 0);
    }

    @Test
    void recoveryLedgerDistinguishesNewOwnAndForeignClaims() throws IOException {
        SqliteProfileRepository repository = repository();
        repository.save(List.of(profile("winner", 100), profile("loser", 100)));
        String challenge = "fixed-recovery";
        LocalDate date = LocalDate.of(2026, 11, 19);

        assertEquals(RecoveryOutcome.AWARDED,
                repository.grantRecovery("winner", challenge, date, PAID_AT));
        assertEquals(RecoveryOutcome.ALREADY_AWARDED,
                repository.grantRecovery("winner", challenge, date, PAID_AT));
        assertThrows(IOException.class,
                () -> repository.grantRecovery("loser", challenge, date, PAID_AT));
        assertEquals(300L, repository.getBalances(java.util.Set.of("winner")).get("winner"));
        assertEquals(100L, repository.getBalances(java.util.Set.of("loser")).get("loser"));
        assertEquals(1, repository.loadChipHistory("winner").size());
        assertTrue(repository.loadChipHistory("loser").isEmpty());
    }

    @Test
    void failedHistoryWriteRollsBackAllAccountsAndHandMarker() throws IOException, SQLException {
        SqliteProfileRepository repository = repository();
        repository.save(List.of(profile("winner", 2_000), profile("loser", 2_000)));
        execute("CREATE TRIGGER reject_history BEFORE INSERT ON chip_history "
                + "WHEN EXISTS (SELECT 1 FROM chip_history WHERE hand_id = NEW.hand_id) "
                + "BEGIN SELECT RAISE(ABORT, 'blocked'); END");
        HandCompletion hand = hand("rollback", "session", 50, -50);
        assertThrows(IOException.class, () -> repository.save(hand));
        assertProfile(repository, "winner", 2_000, 0);
        assertProfile(repository, "loser", 2_000, 0);
        assertTrue(repository.loadChipHistory("winner").isEmpty());
        assertTrue(repository.loadChipHistory("loser").isEmpty());
        execute("DROP TRIGGER reject_history");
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
        execute("DROP TABLE chip_history");
        execute("DROP TABLE settled_hands");
        execute("DROP TABLE recovery_claims");
        execute("PRAGMA user_version = 1");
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
        execute("ALTER TABLE settled_hands DROP COLUMN receipt");
        execute("DROP TABLE recovery_claims");
        execute("PRAGMA user_version = 2");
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
        var first = service.login(firstId, password.toCharArray()).orElseThrow();
        var second = service.login(secondId, password.toCharArray()).orElseThrow();
        CompletedStatistics stats = completed("paid");
        repository.save(HandCompletionFixture.hand("paid", "session",
                Map.of(firstId, HandCompletionFixture.change(firstId, 2_000, -25, stats))));
        var overview = service.getOverview(first);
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
        execute("UPDATE settled_hands SET settled_at = 'not-an-instant'");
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
        assertEquals(application.RecoveryOutcome.AWARDED, repository.grantRecovery(
                "winner", "challenge", java.time.LocalDate.of(2026, 11, 19), rewardTime));
        List<ChipHistoryEntry> history = repository.loadChipHistory("winner");
        assertEquals(ChipHistoryEntry.Type.RECOVERY_REWARD, history.get(0).getType());
        assertEquals(ChipHistoryEntry.Type.HAND_SETTLEMENT, history.get(1).getType());
        assertEquals(10, history.get(1).getSessionNet().orElseThrow());
        execute("UPDATE chip_history SET event_type = 'RECOVERY_REWARD'");
        assertThrows(IOException.class, () -> repository.loadChipHistory("winner"));
        assertProfile(repository, "winner", 410, 1);
    }

    @Test
    void historyKeepsHandBeforeRecoveryAtTheSameTimestamp() throws IOException {
        SqliteProfileRepository repository = repository();
        repository.save(List.of(profile("winner", 200), profile("loser", 400)));
        repository.save(hand("paid", "s", 200, 400, 10, -10));
        LocalDate recoveryDate = LocalDate.ofInstant(PAID_AT, ZoneOffset.UTC);
        RecoveryOutcome outcome = repository.grantRecovery(
                "winner", "challenge", recoveryDate, PAID_AT);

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
        execute("CREATE TRIGGER orphan_history AFTER INSERT ON chip_history "
                + "BEGIN DELETE FROM profiles WHERE id = NEW.profile_id; END");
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
        execute("CREATE TRIGGER skip_receipt BEFORE INSERT ON settled_hands "
                + "BEGIN SELECT RAISE(IGNORE); END");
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

    private void execute(String sql) throws SQLException {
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
        stats.completeHand(handId, false, false, 0, 0);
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
        StoredProfile profile = repository.load().stream()
                .filter(stored -> stored.getProfile().getProfileId().equals(id))
                .findFirst().orElseThrow();
        assertEquals(balance, profile.getChipBalance());
        assertEquals(hands, profile.getStatistics().getCounts().get(Statistic.HANDS));
    }
}
