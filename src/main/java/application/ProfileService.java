package application;

import domain.model.*;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.*;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import security.Pbkdf2PasswordHasher;

/** Creates and authenticates local accounts and saves completed statistics. */
public final class ProfileService {
    private final ProfileRepository repository;
    private final PasswordHasher hasher;
    private final Supplier<String> ids;

    public ProfileService(ProfileRepository repository) {
        this(repository, new Pbkdf2PasswordHasher(), () -> UUID.randomUUID().toString());
    }

    /** Injects storage, hashing and IDs for isolated coordination tests. */
    public ProfileService(ProfileRepository repository, PasswordHasher hasher,
            Supplier<String> ids) {
        this.repository = repository;
        this.hasher = hasher;
        this.ids = ids;
    }

    /** Saves identity and credential together before returning the created profile. */
    public PlayerProfile create(String displayName, char[] password)
            throws IOException, GeneralSecurityException {
        PlayerProfile created = new PlayerProfile(ids.get(), displayName);
        PasswordHash hash = hasher.hash(password);
        StoredProfile stored = new StoredProfile(created, hash);
        repository.insert(stored);
        return created;
    }

    /** Verifies the selected profile's password; failure returns no authenticated identity. */
    public Optional<PlayerProfile> authenticate(String profileId, char[] password)
            throws IOException, GeneralSecurityException {
        requireLookupId(profileId);
        Optional<StoredProfile> stored = findStored(profileId);
        if (stored.isEmpty()) {
            return Optional.empty();
        }
        StoredProfile candidate = stored.orElseThrow();
        PasswordHash hash = candidate.getPasswordHash();
        if (hasher.matches(password, hash)) {
            return stored.map(StoredProfile::getProfile);
        }
        return Optional.empty();
    }

    /** Opens a password-verified, process-local account handle. */
    public Optional<AuthenticatedProfile> login(String profileId, char[] password)
            throws IOException, GeneralSecurityException {
        return authenticate(profileId, password)
                .map(profile -> new AuthenticatedProfile(this, profile));
    }

    /** Returns immutable completed lifetime rates for a password-verified account. */
    public StatisticsView getLifetimeStatistics(AuthenticatedProfile account) throws IOException {
        StoredProfile stored = requireStored(account);
        PlayStats lifetime = PlayStats.fromCompleted(stored.getStatistics());
        return new StatisticsView(lifetime);
    }

    /** Returns the saved virtual chips for a password-verified account. */
    public long getChipBalance(AuthenticatedProfile account) throws IOException {
        return requireStored(account).getChipBalance();
    }

    /** Reads saved chip data without disclosing another account's history. */
    public ProfileOverview getOverview(AuthenticatedProfile account) throws IOException {
        StoredProfile stored = requireStored(account);
        long balance = stored.getChipBalance();
        String profileId = stored.getProfile().getProfileId();
        List<ChipHistoryEntry> history = repository.loadChipHistory(profileId);
        return new ProfileOverview(balance, history);
    }

    private StoredProfile requireStored(AuthenticatedProfile account) throws IOException {
        requireAccount(account);
        String profileId = account.getProfile().getProfileId();
        return findStored(profileId).orElseThrow(() ->
                new IllegalArgumentException("The authenticated account no longer exists."));
    }

    void requireAccount(AuthenticatedProfile account) {
        if (!account.belongsTo(this)) {
            throw new IllegalArgumentException("A login from this profile service is required.");
        }
    }

    /** Public identity lookup only; this method does not authenticate access. */
    public Optional<PlayerProfile> find(String profileId) throws IOException {
        requireLookupId(profileId);
        return findStored(profileId).map(StoredProfile::getProfile);
    }

    private Optional<StoredProfile> findStored(String profileId) throws IOException {
        List<StoredProfile> catalog = repository.load();
        for (StoredProfile stored : catalog) {
            PlayerProfile profile = stored.getProfile();
            if (profile.getProfileId().equals(profileId)) {
                return Optional.of(stored);
            }
        }
        return Optional.empty();
    }

    private void requireLookupId(String profileId) {
        if (profileId.isBlank()) {
            throw new IllegalArgumentException("A nonblank profile ID is required.");
        }
    }

    /** Public immutable identities for selection; credentials are never returned. */
    public List<PlayerProfile> list() throws IOException {
        return repository.load().stream().map(StoredProfile::getProfile)
                .collect(Collectors.toUnmodifiableList());
    }
}
