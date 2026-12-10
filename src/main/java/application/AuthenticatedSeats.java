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
        for (AuthenticatedProfile account : new TreeMap<>(seats).values()) {
            profiles.requireAccount(account);
            if (!accountIds.add(account.getProfile().getProfileId())) {
                throw new IllegalArgumentException("A profile may occupy only one seat.");
            }
        }
        this.seats = Map.copyOf(seats);
    }

    Map<String, String> bind(GameState opening) {
        List<Player> humans = opening.getPlayers().stream()
                .filter(player -> player.getType() == PlayerType.HUMAN)
                .collect(Collectors.toList());
        boolean seatsMatch = humans.size() == seats.size()
                && humans.stream().allMatch(player -> seats.containsKey(player.getSeat()));
        if (!seatsMatch) {
            throw new IllegalArgumentException("Selected players must match authenticated seats.");
        }

        Map<String, String> accounts = new LinkedHashMap<>();
        for (Player player : humans) {
            AuthenticatedProfile account = seats.get(player.getSeat());
            accounts.put(player.getId(), account.getProfile().getProfileId());
        }
        return Map.copyOf(accounts);
    }
}
