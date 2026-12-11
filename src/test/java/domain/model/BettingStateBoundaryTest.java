package domain.model;

import org.junit.jupiter.api.Tag;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

class BettingStateBoundaryTest {
    @Tag("integration")
    @Test
    void correctBigBlindCannotMaskAnIncorrectSmallBlind() {
        FoundationFixtures.Fixture table = FoundationFixtures.fixture();
        table.positions = new HandPositions(0, 3, 2);

        assertThrows(IllegalArgumentException.class, table::build);
    }

    @Tag("integration")
    @Test
    void unfinishedPositionsRequireTwoDealtSeatsAndTheCorrectBigBlind() {
        FoundationFixtures.Fixture wrongBlind = FoundationFixtures.fixture();
        wrongBlind.positions = new HandPositions(0, 1, 3);
        assertThrows(IllegalArgumentException.class, wrongBlind::build);
        FoundationFixtures.Fixture lone = FoundationFixtures.fixture();
        lone.player(0, 6000, PlayerStatus.ACTIVE, 0, 0);
        for (int seat = 1; seat < 6; seat++) lone.player(seat, 0, PlayerStatus.ELIMINATED, 0, 0);
        lone.actor = java.util.Optional.empty();
        lone.betting = new BettingProgress(0, 20, Set.of(), Set.of());
        assertThrows(IllegalArgumentException.class, lone::build);
    }

    @Tag("unit")
    @ParameterizedTest
    @EnumSource(value = GamePhase.class, names = {"SHOWDOWN", "COMPLETION"})
    void terminalSnapshotsRejectRaiseRightsEvenWithoutAnActor(GamePhase phase) {
        BettingProgress bets = new BettingProgress(0, 20, Set.of(), Set.of("p0"));
        assertThrows(IllegalArgumentException.class,
                () -> new RoundState(phase, java.util.Optional.empty(), bets));
    }

    @Tag("integration")
    @Test
    void paidTurnUncontestedSnapshotRetainsFourCommunityCards() {
        FoundationFixtures.Fixture fixture = FoundationFixtures.fixture();
        fixture.board(GamePhase.COMPLETION, 4);
        assertEquals(4, fixture.build().getCommunityCards().size());
    }

    @Tag("unit")
    @Test
    void completedSnapshotAcceptsTheInclusiveRaiseCountSafetyBound() {
        FoundationFixtures.Fixture fixture = FoundationFixtures.fixture();
        fixture.board(GamePhase.COMPLETION, 0);
        BettingHistory history = new BettingHistory("p0", 0, 5980);
        assertEquals(5980, PostflopFixtures.build(fixture, history)
                .getBettingHistory().getPreflopRaiseCount());
    }

    @Tag("unit")
    @Test
    void laterStreetCanRetainContinuationBetWithExactlyEnoughCommittedChips() {
        FoundationFixtures.Fixture fixture = FoundationFixtures.fixture();
        fixture.board(GamePhase.TURN, 4);
        fixture.player(0, 980, PlayerStatus.ACTIVE, 0, 20);
        BettingHistory history = new BettingHistory("p0", 20);
        assertEquals(20, PostflopFixtures.build(fixture, history)
                .getBettingHistory().getFlopCBetAmount().orElseThrow());
    }

    @Tag("unit")
    @Test
    void nominalShortBlindCannotSurvivePostflopOrRecordedAggression() {
        FoundationFixtures.Fixture flop = shortBlind(GamePhase.FLOP, PlayerStatus.ALL_IN);
        assertThrows(IllegalArgumentException.class, flop::build);
        FoundationFixtures.Fixture preflop = shortBlind(GamePhase.PREFLOP, PlayerStatus.ALL_IN);
        assertEquals(20, preflop.build().getCurrentBet());
        assertThrows(IllegalArgumentException.class, () ->
                PostflopFixtures.build(preflop, new BettingHistory("p0", 0)));
        FoundationFixtures.Fixture activeBlind = shortBlind(GamePhase.PREFLOP, PlayerStatus.ACTIVE);
        assertThrows(IllegalArgumentException.class, activeBlind::build);
    }

    @Tag("unit")
    @ParameterizedTest
    @ValueSource(ints = {19, 21})
    void shortAllInBigBlindRequiresTheExactNominalTarget(int target) {
        FoundationFixtures.Fixture preflop = shortBlind(GamePhase.PREFLOP, PlayerStatus.ALL_IN);
        Set<String> active = preflop.betting.getPlayersToAct();
        preflop.betting = new BettingProgress(target, 20, active, active);

        assertThrows(IllegalArgumentException.class, preflop::build);
    }

    @Tag("unit")
    @Test
    void nominalBlindCannotReplaceAHigherCommittedWager() {
        FoundationFixtures.Fixture preflop = shortBlind(GamePhase.PREFLOP, PlayerStatus.ALL_IN);
        preflop.player(1, 979, PlayerStatus.ACTIVE, 21, 21);

        assertThrows(IllegalArgumentException.class, preflop::build);
    }

    private static FoundationFixtures.Fixture shortBlind(GamePhase phase, PlayerStatus status) {
        FoundationFixtures.Fixture fixture = FoundationFixtures.fixture();
        fixture.board(phase, phase == GamePhase.FLOP ? 3 : 0);
        Set<String> active = new HashSet<>(FoundationFixtures.allIds());
        if (status == PlayerStatus.ALL_IN) {
            fixture.player(0, 1985, PlayerStatus.ACTIVE, 0, 0);
            fixture.player(2, 0, status, 15, 15);
            active.remove("p2");
        } else {
            fixture.player(2, 985, status, 15, 15);
        }
        fixture.betting = new BettingProgress(20, 20, active, active);
        return fixture;
    }
}
