package application;

import domain.model.*;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import persistence.SqliteProfileRepository;
import static org.junit.jupiter.api.Assertions.*;

class LifetimeStatisticsTest {
    private static final char[] PASSWORD = "PokerPlayer123".toCharArray();
    private static final PasswordHash HASH = new PasswordHash("AAECAwQFBgcICQoLDA0ODw==",
            "7xdxRO7JQgy8EJPSqLNEqSvFBtDU7JwCjdGfgyTYweY=");

    @TempDir java.nio.file.Path directory;

    @Test
    void lsC01OnlyVerifiedHandlesCanReadLifetimeStatistics()
            throws IOException, GeneralSecurityException {
        MemoryRepository repo = new MemoryRepository();
        ProfileService service = service(repo);
        PlayerProfile profile = service.create("Player", PASSWORD);
        assertTrue(service.login(profile.getProfileId(), new char[0]).isEmpty());
        AuthenticatedProfile account = service.login("profile", PASSWORD).orElseThrow();
        assertEquals(profile.getDisplayName(), account.getProfile().getDisplayName());
        assertEquals(0, service.getLifetimeStatistics(account).getHandsPlayed());
        ProfileService other = service(repo);
        assertThrows(IllegalArgumentException.class, () -> other.getLifetimeStatistics(account));
        repo.data.clear();
        assertThrows(IllegalArgumentException.class, () -> service.getLifetimeStatistics(account));
    }

    @Test
    void lsC06SixDistinctAccountsAreAcceptedAndSevenDistinctAccountsRejected()
            throws IOException, GeneralSecurityException {
        SqliteProfileRepository repo = new SqliteProfileRepository(directory);
        java.util.ArrayDeque<String> ids = new java.util.ArrayDeque<>(
                List.of("a", "b", "c", "d", "e", "f", "g"));
        ProfileService service = new ProfileService(repo, new FixedHasher(), ids::removeFirst);
        List<AuthenticatedProfile> accounts = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            PlayerProfile profile = service.create("Player", PASSWORD);
            accounts.add(service.login(profile.getProfileId(), PASSWORD).orElseThrow());
        }
        Map<Integer, AuthenticatedProfile> seats = new java.util.LinkedHashMap<>();
        Map<String, Long> buyIns = new java.util.LinkedHashMap<>();
        for (int seat = 0; seat < 6; seat++) {
            AuthenticatedProfile account = accounts.get(seat);
            seats.put(seat, account);
            buyIns.put(account.getProfile().getProfileId(), 1000L);
        }
        SetupSession session = new SetupSession();

        session.startSeatedTable(service, seats, repo, buyIns);
        Map<String, String> accepted = session.getProfileIds();
        String lastPlayer = session.getView().orElseThrow().getPlayers().get(5).getId();
        assertEquals(6, accepted.size());
        assertEquals("f", accepted.get(lastPlayer));
        seats.put(6, accounts.get(6));
        buyIns.put("g", 1000L);

        IllegalArgumentException rejected = assertThrows(IllegalArgumentException.class,
                () -> session.startSeatedTable(service, seats, repo, buyIns));
        assertEquals("Choose one to six authenticated human accounts.", rejected.getMessage());
        assertEquals(accepted, session.getProfileIds());
    }

    private static ProfileService service(ProfileRepository repository) {
        return new ProfileService(repository, new FixedHasher(), () -> "profile");
    }

    private static final class FixedHasher implements PasswordHasher {
        @Override public PasswordHash hash(char[] password) {
            return HASH;
        }
        @Override public boolean matches(char[] password, PasswordHash hash) {
            return java.util.Arrays.equals(PASSWORD, password);
        }
    }

    private static final class MemoryRepository implements ProfileRepository {
        private final List<StoredProfile> data = new ArrayList<>();
        @Override public List<StoredProfile> load() {
            return new ArrayList<>(data);
        }

        @Override
        public void insert(StoredProfile profile) {
            data.add(profile);
        }

        @Override public void save(List<StoredProfile> profiles) {
            data.clear();
            data.addAll(profiles);
        }
    }
}
