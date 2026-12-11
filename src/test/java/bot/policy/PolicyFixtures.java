package bot.policy;

import bot.learning.OpponentBeliefs;
import domain.model.*;
import java.util.*;
import java.util.stream.Collectors;

final class PolicyFixtures {
    private PolicyFixtures() { }

    static Fixture table() {
        return new Fixture();
    }

    static final class Fixture {
        int hero = 3;
        int actor = 3;
        int dealer = 0;
        boolean raiseRights = true;
        LegalActions options = PolicyLegalFixtures.wager(20, ActionType.RAISE, 20, 20, 1000);
        GamePhase phase = GamePhase.PREFLOP;
        long[] round = {0, 10, 20, 0, 0, 0};
        long[] hand = round.clone();
        long[] stacks = {1000, 990, 980, 1000, 1000, 1000};
        PlayerStatus[] statuses = new PlayerStatus[6];

        Fixture() {
            Arrays.fill(statuses, PlayerStatus.ACTIVE);
        }

        Fixture street(GamePhase next) {
            phase = next;
            options = PolicyLegalFixtures.wager(0, ActionType.BET, 0, 20, 960);
            Arrays.fill(round, 0);
            Arrays.fill(hand, 40);
            Arrays.fill(stacks, 960);
            return this;
        }

        Fixture eliminated(int seat) {
            round[seat] = 0;
            hand[seat] = 0;
            stacks[seat] = 0;
            statuses[seat] = PlayerStatus.ELIMINATED;
            return this;
        }

        GameState state() {
            List<Card> cards = cards();
            List<PlayerState> players = players(cards);
            long current = Arrays.stream(round).max().orElseThrow();
            Set<String> pending = players.stream().filter(PlayerState::canAct)
                    .map(player -> player.getPlayer().getId()).collect(Collectors.toSet());
            List<Card> community = cards.subList(12, 12 + boardSize());
            GameConfig config = new GameConfig();
            HandPositions positions = new SeatOrder(players).positionsFor(dealer);
            HandContext hand = new HandContext(config, "policy", positions);

            List<Card> undealt = cards.subList(12 + boardSize(), cards.size());
            BoardState board = new BoardState(community, undealt);
            Optional<String> actingPlayer = Optional.of("p" + actor);
            Set<String> mayRaise = raiseRights ? pending : Set.of();
            BettingProgress betting = new BettingProgress(current, 20, pending, mayRaise);
            RoundState roundState = new RoundState(phase, actingPlayer, betting);
            return new GameState(hand, players, board, roundState, new BettingHistory());
        }

        private List<PlayerState> players(List<Card> cards) {
            List<PlayerState> players = new ArrayList<>();
            long total = Arrays.stream(stacks).sum() + Arrays.stream(hand).sum();
            for (int seat = 0; seat < 6; seat++) {
                long stack = stacks[seat] + (seat == 0 ? 6000 - total : 0);
                Player player = new Player("p" + seat, seat,
                        seat == 0 ? PlayerType.HUMAN : PlayerType.BOT, stack);
                List<Card> holes = statuses[seat] == PlayerStatus.ELIMINATED
                        || phase == GamePhase.SETUP ? List.of()
                        : cards.subList(seat * 2, seat * 2 + 2);
                players.add(new PlayerState(player, statuses[seat], holes,
                        round[seat], hand[seat]));
            }
            return players;
        }

        private int boardSize() {
            switch (phase) {
                case FLOP:
                    return 3;
                case TURN:
                    return 4;
                case RIVER:
                    return 5;
                default:
                    return 0;
            }
        }

        void closeRaiseRights(long callCost) {
            raiseRights = false;
            options = PolicyLegalFixtures.passive(callCost);
        }

        PolicyRequest request(double equity) {
            return request(equity, Map.of());
        }

        PolicyRequest request(double equity, Map<String, OpponentBeliefs> beliefs) {
            GameState state = state();
            GameView actingView = state.viewFor("p" + hero);
            long eligiblePot = state.getPot() + options.getCallCost();
            CallValue call = new CallValue(equity, eligiblePot, 0);
            return new PolicyRequest(actingView, options, call, beliefs);
        }
    }

    private static List<Card> cards() {
        return Arrays.stream(Suit.values()).flatMap(suit -> Arrays.stream(Rank.values())
                .map(rank -> new Card(rank, suit))).collect(Collectors.toList());
    }
}
