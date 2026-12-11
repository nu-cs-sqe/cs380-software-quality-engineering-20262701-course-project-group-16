package domain.model;

import application.FundedTableFixture;
import application.GameInitializer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("integration")
class DeckSetupTest {

    @Test
    void sixPlayersReceiveTwoUniqueCardsEach() {
        GameInitializer initializer = new GameInitializer(new GameConfig(),
                new Random(3), new Random(7));
        GameState state = FundedTableFixture.dealtHand(initializer, Set.of(0));
        Set<Card> seen = new HashSet<>();
        assertEquals(6, state.getPlayerStates().size());
        for (PlayerState player : state.getPlayerStates()) {
            assertEquals(2, player.getHoleCards().size());
            for (Card card : player.getHoleCards()) {
                assertTrue(seen.add(card), "A card was dealt to more than one hand");
            }
        }
        assertEquals(12, seen.size());
        assertEquals(40, state.getRemainingDeck().size());
        for (Card card : state.getRemainingDeck()) {
            assertTrue(seen.add(card), "A dealt card remained in the deck");
        }
        assertEquals(52, seen.size());
    }
}
