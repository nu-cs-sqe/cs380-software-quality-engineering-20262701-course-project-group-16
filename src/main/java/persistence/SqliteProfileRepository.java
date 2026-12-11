package persistence;

import application.ChipHistoryEntry;
import application.BuyInLimits;
import application.HandCompletion;
import application.ProfileRepository;
import application.RecoveryClaim;
import application.RecoveryOutcome;
import application.RecoveryService;
import application.RecoveryStore;
import application.TableAccountStore;
import domain.model.GameConfig;
import domain.model.CompletedStatistics;
import domain.model.PasswordHash;
import domain.model.PlayerProfile;
import domain.model.StoredProfile;
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.DateTimeException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;

/** Persists local accounts and lazily imports the legacy catalog in a single transaction. */
public final class SqliteProfileRepository
        implements ProfileRepository, TableAccountStore, RecoveryStore {
    private static final String FIND_PROFILE = SqlSource.read("profiles/find");
    private static final String ENABLE_FOREIGN_KEYS =
            SqlSource.read("profiles/enable-foreign-keys");
    private static final String SET_SCHEMA_VERSION = SqlSource.read("profiles/set-version-4");
    private static final String CREATE_PROFILES = SqlSource.read("profiles/create-table");
    private static final String READ_SCHEMA_VERSION = SqlSource.read("profiles/read-version");
    private static final String LIST_PROFILES = SqlSource.read("profiles/list");
    private static final String INSERT_PROFILE = SqlSource.read("profiles/insert-new");
    private static final String STORE_PROFILE = SqlSource.read("profiles/store");

    private static final int UNINITIALIZED_SCHEMA_VERSION = 0;
    private static final int PROFILE_SCHEMA_VERSION = 1;
    private static final int HISTORY_SCHEMA_VERSION = 2;
    private static final int RECEIPT_SCHEMA_VERSION = 3;
    private static final int SCHEMA_VERSION = 4;
    private static final String STATS_PREFIX = "profile";

    private final Path directory;
    private final String databaseUrl;
    private final ProfileRepository legacy;
    private final Clock clock;
    private final StatisticsProperties statistics = new StatisticsProperties();

    public SqliteProfileRepository(Path directory) {
        this(directory, Clock.systemUTC());
    }

    SqliteProfileRepository(Path directory, Clock clock) {
        this.directory = directory;
        this.clock = clock;
        databaseUrl = "jdbc:sqlite:" + directory.resolve("profiles.db").toUri().toASCIIString();
        legacy = new FileProfileRepository(directory);
    }

    @Override
    public List<StoredProfile> load() throws IOException {
        List<StoredProfile> profiles = queryTransaction(this::readProfiles);
        return List.copyOf(profiles);
    }

    @Override
    public void insert(StoredProfile profile) throws IOException {
        transaction(connection -> insertProfile(connection, profile));
    }

    public void save(List<StoredProfile> profiles) throws IOException {
        requireUniqueProfiles(profiles);
        transaction(connection -> writeProfiles(connection, profiles));
    }

    @Override
    public void save(HandCompletion hand) throws IOException {
        requireSettlementIdentity(hand);
        transaction(connection -> applyHand(connection, hand));
    }

    @Override
    public Map<String, Long> getBalances(Set<String> accountIds) throws IOException {
        Map<String, Long> balances = queryTransaction(
                connection -> readBalances(connection, accountIds));
        return Map.copyOf(balances);
    }

    private Map<String, Long> readBalances(Connection connection, Set<String> accountIds)
            throws SQLException, IOException {
        Map<String, Long> balances = new LinkedHashMap<>();
        for (String accountId : accountIds) {
            StoredProfile profile = findProfile(connection, accountId);
            balances.put(accountId, profile.getChipBalance());
        }
        return balances;
    }

    @Override
    public List<ChipHistoryEntry> loadChipHistory(String profileId) throws IOException {
        List<ChipHistoryEntry> entries = queryTransaction(connection -> {
            List<ChipHistoryEntry> hands = new SqliteChipLedger(connection).readHistory(profileId);
            List<ChipHistoryEntry> rewards =
                    new SqliteRecoveryLedger(connection).readHistory(profileId);
            hands.addAll(rewards);
            return hands;
        });
        entries.sort(Comparator.comparing(ChipHistoryEntry::getTimestamp).reversed());
        return List.copyOf(entries);
    }

    @Override
    public RecoveryOutcome grantRecovery(RecoveryClaim claim) throws IOException {
        return queryTransaction(connection -> applyRecovery(connection, claim));
    }

    private RecoveryOutcome applyRecovery(Connection connection, RecoveryClaim claim)
            throws SQLException, IOException {
        SqliteRecoveryLedger claims = new SqliteRecoveryLedger(connection);
        String profileId = claim.getProfileId();
        if (claims.wasClaimed(profileId, claim.getChallengeId())) {
            return RecoveryOutcome.ALREADY_AWARDED;
        }
        StoredProfile profile = findProfile(connection, profileId);
        if (profile.getChipBalance() >= BuyInLimits.MINIMUM) {
            return RecoveryOutcome.FUNDED;
        }
        if (claims.countClaims(profileId, claim.getDate()) >= RecoveryService.DAILY_LIMIT) {
            return RecoveryOutcome.DAILY_LIMIT;
        }
        saveRecovery(connection, profile, claim);
        return RecoveryOutcome.AWARDED;
    }

    private void saveRecovery(Connection connection, StoredProfile profile, RecoveryClaim claim)
            throws SQLException, IOException {
        long balance = profile.getChipBalance() + RecoveryService.REWARD;
        StoredProfile creditedProfile = new StoredProfile(profile.getProfile(),
                profile.getPasswordHash(), profile.getStatistics(), balance);

        writeProfiles(connection, List.of(creditedProfile));
        new SqliteRecoveryLedger(connection).recordClaim(claim, RecoveryService.REWARD, balance);
    }

    private void requireSettlementIdentity(HandCompletion hand) {
        if (hand.getHandId().isBlank() || hand.getSessionId().isBlank()) {
            throw new IllegalArgumentException("A hand and session ID are required.");
        }
        if (hand.getAccounts().isEmpty() || hand.getAccounts().size() > GameConfig.SEAT_COUNT) {
            throw new IllegalArgumentException("Supply one to six completed accounts.");
        }
    }

    private void applyHand(Connection connection, HandCompletion hand)
            throws SQLException, IOException {
        SqliteChipLedger ledger = new SqliteChipLedger(connection);
        boolean firstPayment = ledger.recordHand(hand, clock.instant());
        if (!firstPayment) {
            return;
        }
        for (Map.Entry<String, HandCompletion.AccountChange> entry
                : hand.getAccounts().entrySet()) {
            applyAccountHand(connection, hand.getHandId(), entry.getKey(), entry.getValue());
        }
    }

    private void applyAccountHand(Connection connection, String handId, String profileId,
            HandCompletion.AccountChange result) throws SQLException, IOException {
        StoredProfile before = findProfile(connection, profileId);
        if (before.getChipBalance() != result.getBalanceBefore()) {
            throw new IOException("Saved balance changed before settlement: " + profileId);
        }
        StoredProfile updated = combineHand(before, result);
        writeProfiles(connection, List.of(updated));
        new SqliteChipLedger(connection).recordChange(profileId, handId, result.getNetChange(),
                updated.getChipBalance());
    }

    private StoredProfile combineHand(StoredProfile before,
            HandCompletion.AccountChange result) {
        CompletedStatistics previous = before.getStatistics();
        CompletedStatistics hand = result.getStatistics();
        CompletedStatistics stats = previous.addHand(hand);
        if (stats == previous) {
            throw new IllegalArgumentException("The hand already appears in legacy statistics.");
        }
        return new StoredProfile(before.getProfile(), before.getPasswordHash(), stats,
                result.getBalanceAfter());
    }

    private StoredProfile findProfile(Connection connection, String id)
            throws SQLException, IOException {
        try (PreparedStatement query = connection.prepareStatement(FIND_PROFILE)) {
            query.setString(1, id);
            try (ResultSet row = query.executeQuery()) {
                if (!row.next()) {
                    throw new IOException("The settlement profile does not exist: " + id);
                }
                return readProfile(row);
            }
        }
    }

    private void transaction(DatabaseWork work) throws IOException {
        queryTransaction(connection -> {
            work.run(connection);
            return Boolean.TRUE;
        });
    }

    private <T> T queryTransaction(DatabaseQuery<T> work) throws IOException {
        Files.createDirectories(directory);
        try (Connection connection = DriverManager.getConnection(databaseUrl)) {
            enableForeignKeys(connection);
            connection.setAutoCommit(false);
            initializeSchemaIfNeeded(connection);
            T result = work.run(connection);
            connection.commit();
            return result;
        } catch (SQLException | IllegalArgumentException | ArithmeticException
                | DateTimeException invalid) {
            throw new IOException("Could not access the local profile database.", invalid);
        }
    }

    private void enableForeignKeys(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(ENABLE_FOREIGN_KEYS);
        }
    }

    private void initializeSchemaIfNeeded(Connection connection)
            throws SQLException, IOException {
        int version = schemaVersion(connection);
        if (version == SCHEMA_VERSION) {
            return;
        }
        upgradeSettlementSchema(connection, version);
        new SqliteRecoveryLedger(connection).createTable();
        try (Statement schema = connection.createStatement()) {
            schema.executeUpdate(SET_SCHEMA_VERSION);
        }
    }

    private void upgradeSettlementSchema(Connection connection, int version)
            throws SQLException, IOException {
        if (version == RECEIPT_SCHEMA_VERSION) {
            return;
        }
        if (version == HISTORY_SCHEMA_VERSION) {
            new SqliteChipLedger(connection).upgradeReceipts();
            return;
        }
        if (version != PROFILE_SCHEMA_VERSION) {
            requireUninitializedSchema(version);
            importLegacyCatalog(connection);
        }
        new SqliteChipLedger(connection).createTables();
    }

    private void requireUninitializedSchema(int version) throws IOException {
        if (version != UNINITIALIZED_SCHEMA_VERSION) {
            throw new IOException("Unsupported local profile database version: " + version);
        }
    }

    private void importLegacyCatalog(Connection connection) throws SQLException, IOException {
        List<StoredProfile> imported = legacy.load();
        try (Statement schema = connection.createStatement()) {
            schema.executeUpdate(CREATE_PROFILES);
            writeProfiles(connection, imported);
        }
    }

    private int schemaVersion(Connection connection) throws SQLException {
        try (Statement query = connection.createStatement();
                ResultSet result = query.executeQuery(READ_SCHEMA_VERSION)) {
            return result.getInt(1);
        }
    }

    private List<StoredProfile> readProfiles(Connection connection)
            throws SQLException, IOException {
        List<StoredProfile> profiles = new ArrayList<>();
        try (Statement query = connection.createStatement();
                ResultSet rows = query.executeQuery(LIST_PROFILES)) {
            while (rows.next()) {
                profiles.add(readProfile(rows));
            }
        }
        return profiles;
    }

    private StoredProfile readProfile(ResultSet row) throws SQLException, IOException {
        String accountId = requiredText(row, "id");
        String displayName = requiredText(row, "display_name");
        PlayerProfile profile = new PlayerProfile(accountId, displayName);
        String salt = requiredText(row, "salt");
        String passwordHash = requiredText(row, "password_hash");
        PasswordHash credential = new PasswordHash(salt, passwordHash);

        Properties completed = new Properties();
        String encodedStatistics = requiredText(row, "completed_statistics");
        completed.load(new StringReader(encodedStatistics));
        String encodedBalance = requiredText(row, "chip_balance");
        long balance = Long.parseLong(encodedBalance);
        CompletedStatistics completedStatistics = statistics.read(completed, STATS_PREFIX);
        return new StoredProfile(profile, credential, completedStatistics, balance);
    }

    static String requiredText(ResultSet row, String column) throws SQLException {
        return Optional.ofNullable(row.getString(column)).orElseThrow(() ->
                new SQLException("Missing profile field: " + column));
    }

    private void insertProfile(Connection connection, StoredProfile profile)
            throws SQLException, IOException {
        try (PreparedStatement insert = connection.prepareStatement(INSERT_PROFILE)) {
            bindProfile(insert, profile);
            if (insert.executeUpdate() == 0) {
                throw new IllegalStateException("The generated profile ID already exists.");
            }
        }
    }

    private void writeProfiles(Connection connection, List<StoredProfile> profiles)
            throws SQLException, IOException {
        try (PreparedStatement store = connection.prepareStatement(STORE_PROFILE)) {
            for (StoredProfile profile : profiles) {
                bindProfile(store, profile);
                if (store.executeUpdate() != 1) {
                    String accountId = profile.getProfile().getProfileId();
                    throw new IOException("Could not store profile: " + accountId);
                }
            }
        }
    }

    private void bindProfile(PreparedStatement store, StoredProfile profile)
            throws SQLException, IOException {
        store.setString(1, profile.getProfile().getProfileId());
        store.setString(2, profile.getProfile().getDisplayName());
        store.setString(3, profile.getPasswordHash().getSaltBase64());
        store.setString(4, profile.getPasswordHash().getHashBase64());
        store.setString(5, encodeStatistics(profile.getStatistics()));
        store.setLong(6, profile.getChipBalance());
    }

    private String encodeStatistics(CompletedStatistics completed) throws IOException {
        Properties properties = new Properties();
        statistics.write(properties, STATS_PREFIX, completed);
        StringWriter output = new StringWriter();
        properties.store(output, "");
        return output.toString();
    }

    private void requireUniqueProfiles(List<StoredProfile> profiles) {
        Set<String> ids = new HashSet<>();
        for (StoredProfile profile : profiles) {
            if (!ids.add(profile.getProfile().getProfileId())) {
                throw new IllegalArgumentException("Profiles must have unique IDs.");
            }
        }
    }

    private interface DatabaseWork {
        void run(Connection connection) throws SQLException, IOException;
    }

    private interface DatabaseQuery<T> {
        T run(Connection connection) throws SQLException, IOException;
    }
}
