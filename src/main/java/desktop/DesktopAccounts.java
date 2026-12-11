package desktop;

import application.*;
import domain.model.PlayerProfile;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.function.Supplier;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

/** Owns password-verified handles for this child process only. */
final class DesktopAccounts {
    private static final Duration IDLE_LIMIT = Duration.ofMinutes(30);
    private final Map<String, Instant> lastAccess = new HashMap<>();
    private final Supplier<Instant> now;
    private final ProfileService profiles;
    private final Map<String, AuthenticatedProfile> signedIn = new HashMap<>();

    DesktopAccounts(ProfileService profiles, Supplier<Instant> now) {
        this.now = now;
        this.profiles = profiles;
    }

    List<Map<String, String>> list() throws IOException {
        return profiles.list().stream().map(this::identity)
                .collect(Collectors.toList());
    }

    Map<String, Object> register(DesktopRequest request)
            throws IOException, GeneralSecurityException {
        char[] password = request.text("password").toCharArray();
        try {
            String name = request.text("name");
            PlayerProfile created = profiles.create(name, password);
            return signIn(created.getProfileId(), password);
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    Map<String, Object> login(DesktopRequest request) throws IOException, GeneralSecurityException {
        char[] password = request.text("password").toCharArray();
        try {
            String id = request.text("accountId");
            return signIn(id, password);
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    private Map<String, Object> signIn(String id, char[] password)
            throws IOException, GeneralSecurityException {
        AuthenticatedProfile account = profiles.login(id, password).orElseThrow(() ->
                new IllegalArgumentException("The account or password is incorrect."));
        Map<String, Object> details = overview(account);
        signedIn.put(id, account);
        lastAccess.put(id, now.get());
        return details;
    }

    void logout(String id) {
        identityFor(id);
        signedIn.remove(id);
        lastAccess.remove(id);
    }

    long idleLimitMillis() { return IDLE_LIMIT.toMillis(); }

    boolean active(String id) {
        return Optional.ofNullable(lastAccess.get(id))
                .filter(last -> now.get().isBefore(last.plus(IDLE_LIMIT))).isPresent();
    }

    String displayName(String id) {
        return identityFor(id).getProfile().getDisplayName();
    }

    private AuthenticatedProfile identityFor(String id) {
        return Optional.ofNullable(signedIn.get(id)).orElseThrow(() ->
                new AuthenticationRequired());
    }

    AuthenticatedProfile require(String id) {
        if (!active(id)) {
            throw new AuthenticationRequired();
        }
        lastAccess.put(id, now.get());
        return identityFor(id);
    }

    static final class AuthenticationRequired extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;

        private AuthenticationRequired() {
            super("Sign in to this account first.");
        }
    }

    Map<String, String> quote(DesktopRequest request) throws IOException {
        String accountId = request.text("accountId");
        AuthenticatedProfile account = require(accountId);
        long balance = profiles.getChipBalance(account);
        long amount = request.text("buyIn").isEmpty()
                ? BuyInLimits.defaultAmount(balance) : request.chips("buyIn");
        BuyInLimits.requireAmount(amount, balance);
        return Map.of("buyIn", Long.toString(amount));
    }

    Map<String, Object> overview(AuthenticatedProfile account) throws IOException {
        ProfileOverview saved = profiles.getOverview(account);
        Map<String, Object> details = new LinkedHashMap<>(identity(account.getProfile()));
        long balance = saved.getBalance();
        details.put("balance", Long.toString(balance));
        String openingBuyIn = balance < BuyInLimits.MINIMUM ? ""
                : Long.toString(BuyInLimits.defaultAmount(balance));
        details.put("openingBuyIn", openingBuyIn);

        List<Map<String, Object>> history = saved.getHistory().stream()
                .map(this::entry).collect(Collectors.toList());
        details.put("history", history);
        StatisticsView lifetime = profiles.getLifetimeStatistics(account);
        details.put("metrics", metrics(lifetime));
        return details;
    }

    static Map<String, Object> metrics(StatisticsView stats) {
        Map<String, Double> rates = new LinkedHashMap<>();
        for (int index = 0; index < StatisticsView.METRICS.size(); index++) {
            String name = StatisticsView.METRICS.get(index);
            stats.getRates().get(index).ifPresent(value -> rates.put(name, value));
        }
        return Map.of("handsPlayed", stats.getHandsPlayed(), "rates", rates);
    }

    private Map<String, String> identity(PlayerProfile profile) {
        return Map.of("accountId", profile.getProfileId(), "name", profile.getDisplayName());
    }

    private Map<String, Object> entry(ChipHistoryEntry entry) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("type", entry.getType().name());
        fields.put("timestamp", entry.getTimestamp().toString());
        fields.put("change", Long.toString(entry.getChange()));
        fields.put("balance", Long.toString(entry.getBalance()));
        entry.getHandId().ifPresent(id -> fields.put("handId", id));
        entry.getSessionId().ifPresent(id -> fields.put("sessionId", id));
        entry.getSessionNet().ifPresent(net -> fields.put("sessionNet", Long.toString(net)));
        return fields;
    }
}
