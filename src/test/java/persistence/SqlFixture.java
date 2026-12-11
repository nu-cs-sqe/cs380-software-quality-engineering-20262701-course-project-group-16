package persistence;

/** Fixed database scenarios shared by the repository and controller integration tests. */
public final class SqlFixture {
    public static final String CLEAR_STATISTICS = SqlSource.read("fixture/clear-statistics");
    public static final String COPY_UNCONSTRAINED_PROFILES =
            SqlSource.read("fixture/copy-unconstrained-profiles");
    public static final String CORRUPT_CLAIM_TIME = SqlSource.read("fixture/corrupt-claim-time");
    public static final String CORRUPT_EVENT_TYPE = SqlSource.read("fixture/corrupt-event-type");
    public static final String CORRUPT_SETTLED_TIME =
            SqlSource.read("fixture/corrupt-settled-time");
    public static final String CORRUPT_STATISTICS = SqlSource.read("fixture/corrupt-statistics");
    public static final String COUNT_HAND = SqlSource.read("fixture/count-hand");
    public static final String DROP_CHIP_HISTORY = SqlSource.read("fixture/drop-chip-history");
    public static final String DROP_IGNORE_CLAIM = SqlSource.read("fixture/drop-ignore-claim");
    public static final String DROP_IGNORE_SECOND_UPDATE =
            SqlSource.read("fixture/drop-ignore-second-update");
    public static final String DROP_PROFILES = SqlSource.read("fixture/drop-profiles");
    public static final String DROP_RECEIPT = SqlSource.read("fixture/drop-receipt");
    public static final String DROP_RECOVERY_CLAIMS =
            SqlSource.read("fixture/drop-recovery-claims");
    public static final String DROP_REJECT_HAND = SqlSource.read("fixture/drop-reject-hand");
    public static final String DROP_REJECT_HISTORY = SqlSource.read("fixture/drop-reject-history");
    public static final String DROP_SETTLED_HANDS = SqlSource.read("fixture/drop-settled-hands");
    public static final String IGNORE_CLAIM = SqlSource.read("fixture/ignore-claim");
    public static final String ORPHAN_HISTORY = SqlSource.read("fixture/orphan-history");
    public static final String REJECT_ACCOUNT = SqlSource.read("fixture/reject-account");
    public static final String REJECT_HAND = SqlSource.read("fixture/reject-hand");
    public static final String REJECT_HISTORY = SqlSource.read("fixture/reject-history");
    public static final String RENAME_PROFILES = SqlSource.read("fixture/rename-profiles");
    public static final String RESTORE_CLAIM_TIME = SqlSource.read("fixture/restore-claim-time");
    public static final String RESTORE_PROFILES = SqlSource.read("fixture/restore-profiles");
    public static final String SCHEMA_UNINITIALIZED =
            SqlSource.read("fixture/schema-uninitialized");
    public static final String SCHEMA_UNSUPPORTED = SqlSource.read("fixture/schema-unsupported");
    public static final String SCHEMA_V1 = SqlSource.read("fixture/schema-v1");
    public static final String SCHEMA_V2 = SqlSource.read("fixture/schema-v2");
    public static final String SCHEMA_V3 = SqlSource.read("fixture/schema-v3");
    public static final String SET_BALANCE = SqlSource.read("fixture/set-balance");
    public static final String SKIP_RECEIPT = SqlSource.read("fixture/skip-receipt");

    public static final String IGNORE_SECOND_UPDATE =
            SqlSource.read("fixture/ignore-second-update");

    private SqlFixture() { }
}
