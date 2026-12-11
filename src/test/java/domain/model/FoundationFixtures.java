package domain.model;

import java.util.*;

/** Test inputs describe explicit snapshots; expected values stay in individual tests. */
final class FoundationFixtures {
    static Card[] cards() {
        List<Card> cards = new ArrayList<>();
        for (Suit suit : Suit.values()) {
            for (Rank rank : Rank.values()) {
                cards.add(new Card(rank, suit));
            }
        }
        return cards.toArray(new Card[0]);
    }
    static final class Fixture {
        GameConfig config = new GameConfig();
        String hand = "h1";
        GamePhase phase = GamePhase.SETUP;
        List<PlayerState> players = new ArrayList<>();
        HandPositions positions = new HandPositions(0, 1, 2);
        Optional<String> actor = Optional.of("p3");
        List<Card> community = new ArrayList<>();
        List<Card> deck = new ArrayList<>();
        BettingProgress betting = new BettingProgress(0, 20, allIds(), allIds());
        Fixture() {
            for (int seat = 0; seat < 6; seat++) {
                Player player = new Player("p" + seat, seat, PlayerType.HUMAN, 1000);
                PlayerState seatBeforeDeal = new PlayerState(
                        player, PlayerStatus.ACTIVE, List.of(), 0, 0);
                players.add(seatBeforeDeal);
            }
        }
        void player(int seat, long chips, PlayerStatus status, long round, long hand) {
            List<Card> cards = players.get(seat).getHoleCards();
            Player player = new Player("p" + seat, seat, PlayerType.HUMAN, chips);
            List<Card> holeCards = status == PlayerStatus.ELIMINATED ? List.of() : cards;
            PlayerState updated = new PlayerState(player, status, holeCards, round, hand);
            players.set(seat, updated);
        }
        void deal() {
            Card[] cards = FoundationFixtures.cards();
            for (int seat = 0; seat < 6; seat++) {
                PlayerState old = players.get(seat);
                if (old.getStatus() != PlayerStatus.ELIMINATED) {
                    Player player = old.getPlayer();
                    PlayerStatus status = old.getStatus();
                    int firstHoleIndex = seat * 2;
                    Card firstHoleCard = cards[firstHoleIndex];
                    Card secondHoleCard = cards[firstHoleIndex + 1];
                    List<Card> holeCards = List.of(firstHoleCard, secondHoleCard);
                    PlayerState dealt = new PlayerState(player, status, holeCards,
                            old.getRoundContribution(), old.getHandContribution());

                    players.set(seat, dealt);
                }
            }
            deck = new ArrayList<>(Arrays.asList(cards).subList(12, 52));
            phase = GamePhase.PREFLOP;
        }
        void board(GamePhase target, int size) {
            deal();
            phase = target;
            community = new ArrayList<>(deck.subList(0, size));
            deck = new ArrayList<>(deck.subList(size, deck.size()));
            if (target == GamePhase.SHOWDOWN || target == GamePhase.COMPLETION) {
                actor = Optional.empty();
                betting = new BettingProgress(0, 20, Set.of(), Set.of());
            }
        }
        GameState build() {
            return new GameState(
                    new HandContext(config, hand, positions),
                    players,
                    new BoardState(community, deck),
                    new RoundState(phase, actor, betting),
                    new BettingHistory());
        }
    }
    static Fixture fixture() {
        return new Fixture();
    }
    static Fixture opening() {
        Fixture fixture = fixture();
        fixture.deal();
        fixture.player(1, 990, PlayerStatus.ACTIVE, 10, 10);
        fixture.player(2, 980, PlayerStatus.ACTIVE, 20, 20);
        fixture.betting = new BettingProgress(20, 20, allIds(), allIds());
        return fixture;
    }
    static Set<String> allIds() {
        return Set.of("p0", "p1", "p2", "p3", "p4", "p5");
    }
}
