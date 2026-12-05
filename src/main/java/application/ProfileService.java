package application;

import domain.model.PlayerProfile;
import domain.model.StoredProfile;
import domain.model.CompletedStatistics;
import domain.model.PlayStats;
import java.util.Map;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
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
        repository.insert(new StoredProfile(created, hasher.hash(password)));
        return created;
    }

    /** Verifies the selected profile's password; failure returns no authenticated identity. */
    public Optional<PlayerProfile> authenticate(String profileId, char[] password)
            throws IOException, GeneralSecurityException {
        requireLookupId(profileId);
        Optional<StoredProfile> stored = findStored(profileId);
        if (stored.isPresent()
                && hasher.matches(password, stored.orElseThrow().getPasswordHash())) {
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
        return new StatisticsView(PlayStats.fromCompleted(requireStored(account).getStatistics()));
    }

    /** Returns the saved virtual chips for a password-verified account. */
    public long getChipBalance(AuthenticatedProfile account) throws IOException {
        return requireStored(account).getChipBalance();
    }

    /** Reads saved chip data without disclosing another account's history. */
    public ProfileOverview getOverview(AuthenticatedProfile account) throws IOException {
        StoredProfile stored = requireStored(account);
        return new ProfileOverview(stored.getChipBalance(),
                repository.loadChipHistory(stored.getProfile().getProfileId()));
    }

    private StoredProfile requireStored(AuthenticatedProfile account) throws IOException {
        requireAccount(account);
        return findStored(account.getProfile().getProfileId()).orElseThrow(() ->
                new IllegalArgumentException("The authenticated account no longer exists."));
    }

    void requireAccount(AuthenticatedProfile account) {
        if (!account.belongsTo(this)) {
            throw new IllegalArgumentException("A login from this profile service is required.");
        }
    }

    // Only the application hand-completion boundary supplies these authoritative deltas.
    void saveCompleted(Map<String, AuthenticatedProfile> accountsByPlayerId,
            Map<String, CompletedStatistics> handsByPlayerId) throws IOException {
        requireBoundHandDeltas(accountsByPlayerId, handsByPlayerId);
        repository.mergeCompletedHands(bindStatisticsToProfiles(accountsByPlayerId,
                handsByPlayerId));
    }

    private static void requireBoundHandDeltas(
            Map<String, AuthenticatedProfile> accountsByPlayerId,
            Map<String, CompletedStatistics> handsByPlayerId) {
        if (!handsByPlayerId.keySet().containsAll(accountsByPlayerId.keySet())) {
            throw new IllegalArgumentException("Every bound player requires a completed hand.");
        }
    }

    private Map<String, CompletedStatistics> bindStatisticsToProfiles(
            Map<String, AuthenticatedProfile> accountsByPlayerId,
            Map<String, CompletedStatistics> handsByPlayerId) {
        Map<String, CompletedStatistics> handsByProfileId = new LinkedHashMap<>();
        accountsByPlayerId.forEach((playerId, account) -> {
            requireAccount(account);
            String profileId = account.getProfile().getProfileId();
            handsByProfileId.put(profileId, handsByPlayerId.get(playerId));
        });
        return handsByProfileId;
    }

    /** Public identity lookup only; this method does not authenticate access. */
    public Optional<PlayerProfile> find(String profileId) throws IOException {
        requireLookupId(profileId);
        return findStored(profileId).map(StoredProfile::getProfile);
    }

    private Optional<StoredProfile> findStored(String profileId) throws IOException {
        return repository.load().stream()
                .filter(profile -> profile.getProfile().getProfileId().equals(profileId))
                .findFirst();
    }

    private static void requireLookupId(String profileId) {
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
