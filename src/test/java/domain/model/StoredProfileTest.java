package domain.model;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

@Tag("unit")
class StoredProfileTest {
    @Test
    void spC02RetainsImmutableIdentityAndCredential() {
        PlayerProfile profile = new PlayerProfile("id", "玩家");
        PasswordHash hash = new PasswordHash("AAECAwQFBgcICQoLDA0ODw==",
                "7xdxRO7JQgy8EJPSqLNEqSvFBtDU7JwCjdGfgyTYweY=");
        StoredProfile stored = new StoredProfile(profile, hash);
        assertSame(profile, stored.getProfile());
        assertSame(hash, stored.getPasswordHash());
    }

    @Test
    void stC04StoredSnapshotRequiresStatisticsAndRetainsImmutableIdentity() {
        PlayerProfile identity = new PlayerProfile("id", "Player");
        PasswordHash hash = new PasswordHash("AAECAwQFBgcICQoLDA0ODw==",
                "7xdxRO7JQgy8EJPSqLNEqSvFBtDU7JwCjdGfgyTYweY=");
        CompletedStatistics stats = new CompletedStatistics();
        StoredProfile record = new StoredProfile(identity, hash, stats);
        assertSame(stats, record.getStatistics());
        assertSame(identity, record.getProfile());
        assertSame(hash, record.getPasswordHash());
    }

    @Test
    void balancesRequireNonnegativeChipsAndPermitZero() {
        PlayerProfile profile = new PlayerProfile("id", "Player");
        PasswordHash hash = new PasswordHash("AAECAwQFBgcICQoLDA0ODw==",
                "7xdxRO7JQgy8EJPSqLNEqSvFBtDU7JwCjdGfgyTYweY=");
        CompletedStatistics stats = new CompletedStatistics();
        assertThrows(IllegalArgumentException.class,
                () -> new StoredProfile(profile, hash, stats, -1));
        assertEquals(0, new StoredProfile(profile, hash, stats, 0).getChipBalance());
    }
}
