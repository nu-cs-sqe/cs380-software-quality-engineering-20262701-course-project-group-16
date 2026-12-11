package domain.model;

import org.junit.jupiter.api.Tag;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class GameSetupTest {
    private static final class DealerRandom extends Random {
        private static final long serialVersionUID = 1L;
        private final int selected;
        int calls;
        int bound;
        DealerRandom(int selected) {
            this.selected = selected;
        }
        @Override public int nextInt(int bound) {
            calls++;
            this.bound = bound;
            return selected;
        }
    }

    private static GameSetup setup(int dealer) {
        return new GameSetup(new GameConfig(), new DealerRandom(dealer));
    }

    @Tag("integration")
    @Test
    void GU_01() {
        GameState state = new GameSetup().create(Set.of(0, 1));

        assertEquals(6, state.getPlayers().size());
        assertEquals(6000, state.getTotalChips());
        assertEquals(30, state.getPot());
        assertTrue(state.getDealerSeat()>=0 && state.getDealerSeat()<6);
    }

    @Tag("integration")
    @Test
    void GU_04() {
        DealerRandom random = new DealerRandom(0);
        GameSetup setup = new GameSetup(new GameConfig(), random);

        assertThrows(IllegalArgumentException.class, () -> setup.create(Set.of(-1)));
        assertEquals(0, random.calls);
    }

    @Tag("unit")
    @Test
    void GU_05() {
        DealerRandom random = new DealerRandom(0);
        GameSetup setup = new GameSetup(new GameConfig(), random);

        assertThrows(IllegalArgumentException.class, () -> setup.create(Set.of()));
        assertEquals(0, random.calls);
    }

    @Tag("unit")
    @Test
    void GU_06() {
        DealerRandom random = new DealerRandom(0);
        GameSetup setup = new GameSetup(new GameConfig(), random);

        Set<Integer> tooManySeats = Set.of(0, 1, 2, 3, 4, 5, 6);
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> setup.create(tooManySeats));
        assertEquals("Human count must be between one and six.", error.getMessage());
        assertEquals(0, random.calls);
    }

    @Tag("integration")
    @Test
    void GU_07() {
        DealerRandom random = new DealerRandom(0);
        GameSetup setup = new GameSetup(new GameConfig(), random);

        assertThrows(IllegalArgumentException.class, () -> setup.create(Set.of(2147483647)));
        assertEquals(0, random.calls);
    }

    @Tag("integration")
    @Test
    void GU_08() {
        GameState state = setup(0).create(Set.of(0));

        assertEquals(6, state.getPlayers().size());
        assertEquals(1, state.getPlayers().stream()
                .filter(p -> p.getType() == PlayerType.HUMAN).count());
        assertEquals(5, state.getPlayers().stream()
                .filter(p -> p.getType() == PlayerType.BOT).count());
        assertEquals(6, state.getPlayers().stream().map(Player::getId).distinct().count());
        for (int seat = 0; seat < 6; seat++) {
            Player p = state.getPlayers().get(seat);

            assertEquals(seat, p.getSeat());
            assertEquals(seat<1?PlayerType.HUMAN:PlayerType.BOT, p.getType());
        }
    }

    @Tag("integration")
    @Test
    void GU_09() {
        GameState state = setup(0).create(Set.of(0, 1));

        assertEquals(6, state.getPlayers().size());
        assertEquals(2, state.getPlayers().stream()
                .filter(p -> p.getType() == PlayerType.HUMAN).count());
        assertEquals(4, state.getPlayers().stream()
                .filter(p -> p.getType() == PlayerType.BOT).count());
        assertEquals(6, state.getPlayers().stream().map(Player::getId).distinct().count());
        for (int seat = 0; seat < 6; seat++) {
            Player p = state.getPlayers().get(seat);

            assertEquals(seat, p.getSeat());
            assertEquals(seat<2?PlayerType.HUMAN:PlayerType.BOT, p.getType());
        }
    }

    @Tag("integration")
    @Test
    void GU_10() {
        GameState state = setup(0).create(Set.of(0, 1, 2, 3, 4));

        assertEquals(6, state.getPlayers().size());
        assertEquals(5, state.getPlayers().stream()
                .filter(p -> p.getType() == PlayerType.HUMAN).count());
        assertEquals(1, state.getPlayers().stream()
                .filter(p -> p.getType() == PlayerType.BOT).count());
        assertEquals(6, state.getPlayers().stream().map(Player::getId).distinct().count());
        for (int seat = 0; seat < 6; seat++) {
            Player p = state.getPlayers().get(seat);

            assertEquals(seat, p.getSeat());
            assertEquals(seat<5?PlayerType.HUMAN:PlayerType.BOT, p.getType());
        }
    }

    @Tag("integration")
    @Test
    void GU_11() {
        GameState state = setup(0).create(Set.of(0, 1, 2, 3, 4, 5));

        assertEquals(6, state.getPlayers().size());
        assertEquals(6, state.getPlayers().stream()
                .filter(p -> p.getType() == PlayerType.HUMAN).count());
        assertEquals(0, state.getPlayers().stream()
                .filter(p -> p.getType() == PlayerType.BOT).count());
        assertEquals(6, state.getPlayers().stream().map(Player::getId).distinct().count());
        for (int seat = 0; seat < 6; seat++) {
            Player p = state.getPlayers().get(seat);

            assertEquals(seat, p.getSeat());
            assertEquals(PlayerType.HUMAN, p.getType());
        }
    }

    @Tag("integration")
    @Test
    void GU_12() {
        GameState state = setup(0).create(Set.of(0, 1));

        assertEquals(0, state.getDealerSeat());
        assertEquals(1, state.getSmallBlindSeat());
        assertEquals(2, state.getBigBlindSeat());
        assertEquals(990, state.getPlayers().get(1).getChipStack());
        assertEquals(980, state.getPlayers().get(2).getChipStack());
        for (int seat : new int[]{0, 3, 4, 5}) assertEquals(1000,
                state.getPlayers().get(seat).getChipStack());
        assertEquals(3, state.getCurrentActorSeat().orElseThrow());
        assertEquals(state.getPlayers().get(3).getId(), state.getCurrentActorId().orElseThrow());
        assertEquals(20, state.getCurrentBet());
        assertEquals(20, state.getLastFullRaiseSize());
        assertEquals(30, state.getPot());
        assertEquals(10, state.getPlayerStates().get(1).getRoundContribution());
        assertEquals(10, state.getPlayerStates().get(1).getHandContribution());
        assertEquals(20, state.getCommittedChips(2));
        assertEquals(6000, state.getTotalChips());
    }

    @Tag("integration")
    @Test
    void GU_13() {
        DealerRandom random = new DealerRandom(0);
        GameState state = new GameSetup(new GameConfig(), random).create(Set.of(0, 1));

        assertEquals(1, random.calls);
        assertEquals(6, random.bound);
        assertEquals(0, state.getDealerSeat());
        assertEquals(1, state.getSmallBlindSeat());
        assertEquals(2, state.getBigBlindSeat());
        assertEquals(3, state.getCurrentActorSeat().orElseThrow());
    }

    @Tag("integration")
    @Test
    void GU_14() {
        DealerRandom random = new DealerRandom(1);
        GameState state = new GameSetup(new GameConfig(), random).create(Set.of(0, 1));

        assertEquals(1, random.calls);
        assertEquals(6, random.bound);
        assertEquals(1, state.getDealerSeat());
        assertEquals(2, state.getSmallBlindSeat());
        assertEquals(3, state.getBigBlindSeat());
        assertEquals(4, state.getCurrentActorSeat().orElseThrow());
    }

    @Tag("integration")
    @Test
    void GU_15() {
        DealerRandom random = new DealerRandom(2);
        GameState state = new GameSetup(new GameConfig(), random).create(Set.of(0, 1));

        assertEquals(1, random.calls);
        assertEquals(6, random.bound);
        assertEquals(2, state.getDealerSeat());
        assertEquals(3, state.getSmallBlindSeat());
        assertEquals(4, state.getBigBlindSeat());
        assertEquals(5, state.getCurrentActorSeat().orElseThrow());
    }

    @Tag("integration")
    @Test
    void GU_16() {
        DealerRandom random = new DealerRandom(3);
        GameState state = new GameSetup(new GameConfig(), random).create(Set.of(0, 1));

        assertEquals(1, random.calls);
        assertEquals(6, random.bound);
        assertEquals(3, state.getDealerSeat());
        assertEquals(4, state.getSmallBlindSeat());
        assertEquals(5, state.getBigBlindSeat());
        assertEquals(0, state.getCurrentActorSeat().orElseThrow());
    }

    @Tag("integration")
    @Test
    void GU_17() {
        DealerRandom random = new DealerRandom(4);
        GameState state = new GameSetup(new GameConfig(), random).create(Set.of(0, 1));

        assertEquals(1, random.calls);
        assertEquals(6, random.bound);
        assertEquals(4, state.getDealerSeat());
        assertEquals(5, state.getSmallBlindSeat());
        assertEquals(0, state.getBigBlindSeat());
        assertEquals(1, state.getCurrentActorSeat().orElseThrow());
    }

    @Tag("integration")
    @Test
    void GU_18() {
        DealerRandom random = new DealerRandom(5);
        GameState state = new GameSetup(new GameConfig(), random).create(Set.of(0, 1));

        assertEquals(1, random.calls);
        assertEquals(6, random.bound);
        assertEquals(5, state.getDealerSeat());
        assertEquals(0, state.getSmallBlindSeat());
        assertEquals(1, state.getBigBlindSeat());
        assertEquals(2, state.getCurrentActorSeat().orElseThrow());
    }

    @Tag("integration")
    @Test
    void GU_19() {
        GameState state = setup(0).create(Set.of(0, 1));

        assertEquals(GamePhase.SETUP, state.getPhase());
        assertTrue(state.getCommunityCards().isEmpty());
        assertTrue(state.getRemainingDeck().isEmpty());
        Set<String> dealtPlayerIds = new HashSet<>();
        for (PlayerState player : state.getPlayerStates()) {
            assertEquals(PlayerStatus.ACTIVE, player.getStatus());
            assertTrue(player.getHoleCards().isEmpty());
            dealtPlayerIds.add(player.getPlayer().getId());
        }

        assertEquals(dealtPlayerIds, state.getBettingProgress().getPlayersToAct());
        assertEquals(dealtPlayerIds, state.getBettingProgress().getPlayersAllowedToRaise());
    }

    @Tag("integration")
    @Test
    void GU_20() {
        GameState state = new GameSetup(new GameConfig(2000, 20, 40),
                new DealerRandom(0)).create(Set.of(0, 1));
        assertEquals(1980, state.getPlayers().get(1).getChipStack());
        assertEquals(1960, state.getPlayers().get(2).getChipStack());
        assertEquals(60, state.getPot());
        assertEquals(12000, state.getTotalChips());
        assertEquals(40, state.getCurrentBet());
        assertEquals(40, state.getLastFullRaiseSize());
    }

    @Tag("integration")
    @Test
    void GU_21() {
        GameSetup setup = new GameSetup(new GameConfig(20, 10, 20), new DealerRandom(0));
        GameState state = setup.create(Set.of(0));
        PlayerState bigBlind = state.getPlayerStates().get(2);
        assertEquals(0, bigBlind.getPlayer().getChipStack());
        assertEquals(PlayerStatus.ALL_IN, bigBlind.getStatus());
        assertEquals(20, bigBlind.getHandContribution());
        assertFalse(state.getBettingProgress().getPlayersToAct()
                .contains(bigBlind.getPlayer().getId()));
        assertFalse(state.getBettingProgress().getPlayersAllowedToRaise()
                .contains(bigBlind.getPlayer().getId()));
        assertEquals(120, state.getTotalChips());
    }

    @Tag("integration")
    @Test
    void GU_22() {
        GameSetup setup = new GameSetup(new GameConfig(2, 1, 2), new DealerRandom(0));
        GameState state = setup.create(Set.of(0));

        assertEquals(1, state.getPlayers().get(1).getChipStack());
        assertEquals(0, state.getPlayers().get(2).getChipStack());
        assertEquals(3, state.getPot());
        assertEquals(12, state.getTotalChips());
    }

    @Tag("integration")
    @Test
    void GU_23() {
        long stack = Long.MAX_VALUE / 6;
        GameSetup setup = new GameSetup(new GameConfig(stack, 1, 2), new DealerRandom(0));
        GameState state = setup.create(Set.of(0, 1, 2, 3, 4, 5));
        long expectedTableTotal = stack * 6;
        long expectedSmallBlindStack = stack - 1;
        long expectedBigBlindStack = stack - 2;

        assertEquals(expectedTableTotal, state.getTotalChips());
        assertEquals(expectedSmallBlindStack, state.getPlayers().get(1).getChipStack());
        assertEquals(expectedBigBlindStack, state.getPlayers().get(2).getChipStack());
    }

    @Tag("integration")
    @Test
    void GU_24() {
        DealerRandom random = new DealerRandom(0);
        GameSetup setup = new GameSetup(new GameConfig(), random);
        GameState first = setup.create(Set.of(0, 1));
        GameState second = setup.create(Set.of(0, 1, 2, 3, 4, 5));

        assertNotEquals(first.getHandId(), second.getHandId());
        Set<String> ids = new HashSet<>();
        first.getPlayers().forEach(p -> ids.add(p.getId()));
        second.getPlayers().forEach(p -> assertFalse(ids.contains(p.getId())));
        assertEquals(2, first.getPlayers().stream()
                .filter(p -> p.getType() == PlayerType.HUMAN).count());
        assertEquals(6000, first.getTotalChips());
        assertEquals(2, random.calls);
    }

    @Tag("integration")
    @Test
    void GU_25() {
        GameSetup first = new GameSetup(new GameConfig(), new Random(2026));
        GameSetup second = new GameSetup(new GameConfig(), new Random(2026));

        for (int match = 0; match < 12; match++) {
            int firstDealerSeat = first.create(Set.of(0, 1)).getDealerSeat();
            int secondDealerSeat = second.create(Set.of(0, 1)).getDealerSeat();
            assertEquals(firstDealerSeat, secondDealerSeat);
        }
    }

    @Tag("integration")
    @Test
    void rejectsSelectedSeatsImmediatelyOutsideTheTableBeforeChoosingADealer() {
        DealerRandom random = new DealerRandom(0);
        GameSetup game = new GameSetup(new GameConfig(), random);
        for (int seat : List.of(-1, GameConfig.SEAT_COUNT)) {
            assertThrows(IllegalArgumentException.class, () -> game.create(Set.of(seat)));
        }
        assertEquals(0, random.calls);
    }

}
