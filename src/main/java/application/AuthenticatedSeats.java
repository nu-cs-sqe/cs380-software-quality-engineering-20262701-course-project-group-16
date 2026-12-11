package application;

import domain.model.*;
import java.util.*;
import java.util.stream.Collectors;

/** Authenticated accounts assigned to physical seats for the opening deal. */
final class AuthenticatedSeats {
    private final Map<Integer, AuthenticatedProfile> seats;

    AuthenticatedSeats(ProfileService profiles, Map<Integer, AuthenticatedProfile> seats) {
        if (seats.isEmpty() || seats.size() > GameConfig.SEAT_COUNT) {
            throw new IllegalArgumentException("Choose one to six authenticated human accounts.");
        }
        Set<String> accountIds = new HashSet<>();
        Map<Integer, AuthenticatedProfile> orderedSeats = new TreeMap<>(seats);
        for (AuthenticatedProfile account : orderedSeats.values()) {
            profiles.requireAccount(account);
            PlayerProfile profile = account.getProfile();
            String accountId = profile.getProfileId();
            if (!accountIds.add(accountId)) {
                throw new IllegalArgumentException("A profile may occupy only one seat.");
            }
        }
        this.seats = Map.copyOf(seats);
    }

    Map<String, String> bind(GameState opening) {
        List<Player> humans = opening.getPlayers().stream()
                .filter(player -> player.getType() == PlayerType.HUMAN)
                .collect(Collectors.toList());
        if (!matchesSelectedSeats(humans)) {
            throw new IllegalArgumentException("Selected players must match authenticated seats.");
        }

        Map<String, String> accounts = new LinkedHashMap<>();
        for (Player player : humans) {
            int seat = player.getSeat();
            AuthenticatedProfile account = seats.get(seat);
            PlayerProfile profile = account.getProfile();
            accounts.put(player.getId(), profile.getProfileId());
        }
        return Map.copyOf(accounts);
    }

    private boolean matchesSelectedSeats(List<Player> humans) {
        if (humans.size() != seats.size()) {
            return false;
        }
        return humans.stream().allMatch(player -> seats.containsKey(player.getSeat()));
    }
}
