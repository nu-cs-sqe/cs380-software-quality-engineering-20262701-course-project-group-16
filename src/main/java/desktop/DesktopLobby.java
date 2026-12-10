package desktop;

import application.AuthenticatedProfile;
import application.BuyInLimits;
import application.TableAccountStore;
import com.google.gson.JsonElement;
import domain.model.GameConfig;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Resolves lobby choices into the funded human seats used to start a table. */
final class DesktopLobby {
    private final Map<Integer, AuthenticatedProfile> humans = new LinkedHashMap<>();
    private final Map<String, Long> buyIns = new LinkedHashMap<>();

    static DesktopLobby forPreview(DesktopRequest request, DesktopAccounts accounts) {
        DesktopLobby roster = new DesktopLobby();
        for (JsonElement value : request.array("seats")) {
            DesktopRequest seat = new DesktopRequest(value);
            if (seat.has("buyIn")) {
                roster.add(seat, accounts);
            }
        }
        return roster;
    }

    static DesktopLobby forStart(DesktopRequest request, DesktopAccounts accounts) {
        DesktopLobby roster = new DesktopLobby();
        for (JsonElement value : request.array("seats")) {
            DesktopRequest seat = new DesktopRequest(value);
            roster.add(seat, accounts);
        }
        return roster;
    }

    private void add(DesktopRequest seat, DesktopAccounts accounts) {
        String id = seat.text("accountId");
        int index = availableSeat(seat);
        if (buyIns.containsKey(id)) {
            throw new IllegalArgumentException("Choose each account only once.");
        }
        humans.put(index, accounts.require(id));
        buyIns.put(id, seat.chips("buyIn"));
    }

    private int availableSeat(DesktopRequest seat) {
        long index = seat.has("seat") ? seat.number("seat") : humans.size();
        if (index < 0 || index >= GameConfig.SEAT_COUNT || humans.containsKey((int) index)) {
            throw new IllegalArgumentException("Choose a different available seat.");
        }
        return (int) index;
    }

    Map<Integer, AuthenticatedProfile> humans() { return Map.copyOf(humans); }

    Map<String, Long> buyIns() { return Map.copyOf(buyIns); }

    Map<String, Object> preview(TableAccountStore store) throws IOException {
        if (!buyIns.isEmpty()) {
            BuyInLimits.requireOpening(buyIns, store.getBalances(buyIns.keySet()));
        }
        List<Map<String, Object>> seats = new ArrayList<>();
        humans.forEach((index, player) -> {
            String id = player.getProfile().getProfileId();
            String buyIn = Long.toString(buyIns.get(id));
            seats.add(Map.of("seat", index, "accountId", id, "buyIn", buyIn));
        });
        return Map.of("seats", seats, "capacity", GameConfig.SEAT_COUNT,
                "bots", GameConfig.SEAT_COUNT - seats.size(), "canStart", !seats.isEmpty());
    }
}
