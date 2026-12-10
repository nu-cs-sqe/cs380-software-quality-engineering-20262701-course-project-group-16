package ui;

import static ui.UiComponents.find;
import static ui.UiComponents.selectLanguage;

import application.GameInitializer;
import application.SetupSession;
import application.SetupView;
import domain.model.GameConfig;
import domain.model.GamePhase;
import domain.model.ShowdownResult;
import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.awt.FontMetrics;
import java.lang.reflect.InvocationTargetException;
import java.util.Random;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.*;

class PlayedGamePanelTest {
    @Test
    void noActionControlsAreEnabledBeforeStart() throws InterruptedException,
            InvocationTargetException {
        onEdt(() -> {
            GamePanel panel = UiBotFixtures.passive(new SetupSession());
            for (String name : new String[]{"fold", "check", "call"}) {
                assertFalse(find(panel, name, JButton.class).isEnabled());
            }
        });
    }

    @ParameterizedTest(name = "UI-PLAY01-{0}: bots and private human handoff")
    @ValueSource(ints = {0, 1})
    void humanActionsDriveBotsAndTheFlopWithoutExposingCards(int language)
            throws InterruptedException, InvocationTargetException {
        onEdt(() -> {
            SetupSession session = session(new GameConfig());
            GamePanel panel = panel(session, language);
            start(panel, 2);
            assertEquals(0, view(session).getCurrentActorSeat());
            assertEquals(90, view(session).getPot());
            assertEquals(language == 0 ? "Call 20" : "跟注 20",
                    find(panel, "call", JButton.class).getText());
            assertTrue(find(panel, "fold", JButton.class).isEnabled());
            assertFalse(find(panel, "check", JButton.class).isEnabled());
            find(panel, "reveal", JButton.class).doClick();
            assertNotEquals("--", find(panel, "hole0", JLabel.class).getText());
            find(panel, "call", JButton.class).doClick();
            assertEquals(1, view(session).getCurrentActorSeat());
            assertEquals(1, view(session).getViewerSeat());
            assertEquals("--", find(panel, "hole0", JLabel.class).getText());
            assertEquals(language == 0 ? "Call 10" : "跟注 10",
                    find(panel, "call", JButton.class).getText());
            find(panel, "call", JButton.class).doClick();
            assertEquals(GamePhase.FLOP, view(session).getPhase());
            assertEquals(3, view(session).getCommunityCards().size());
            assertEquals(120, view(session).getPot());
            assertEquals(language == 0 ? "Flop" : "翻牌",
                    find(panel, "phase", JLabel.class).getText());
            assertEquals(language == 0 ? "Chips: 980" : "筹码：980",
                    find(panel, "seatStack1", JLabel.class).getText());
            assertTrue(find(panel, "check", JButton.class).isEnabled());
            assertFalse(find(panel, "call", JButton.class).isEnabled());
            assertEquals(6, session.getAcceptedActions().size());
            for (int seat = 0; seat < 6; seat++) assertEquals("▧  ▧",
                    find(panel, "seatCards" + seat, JLabel.class).getText());
        });
    }

    @ParameterizedTest(name = "UI-PLAY02-{0}: full played hand in selected language")
    @ValueSource(ints = {0, 1})
    void controlledHandShowsRealTieAndAwaitingSettlement(int language) throws InterruptedException,
            InvocationTargetException {
        onEdt(() -> {
            SetupSession session = session(new GameConfig());
            GamePanel panel = panel(session, language);
            start(panel, 6);
            int[] seats = {3, 4, 5, 0, 1, 2};
            for (int seat : seats) {
                assertEquals(seat, view(session).getCurrentActorSeat());
                String action = seat == 4 ? "fold" : seat == 2 ? "check" : "call";
                assertTrue(find(panel, action, JButton.class).isEnabled());
                find(panel, action, JButton.class).doClick();
            }
            for (int index = 0; index < 15; index++) {
                assertTrue(find(panel, "check", JButton.class).isEnabled());
                find(panel, "check", JButton.class).doClick();
            }
            ShowdownResult result = session.getResult().orElseThrow();
            assertEquals(5, result.getWinnerIds().size());
            assertEquals(21, session.getAcceptedActions().size());
            assertEquals(100, view(session).getPot());
            assertEquals(5900, view(session).getPlayers().stream()
                    .mapToLong(player -> player.getChipStack()).sum());
            assertEquals(GamePhase.SHOWDOWN, view(session).getPhase());
            assertEquals(language == 0 ? "Folded" : "已弃牌",
                    find(panel, "seatStatus4", JLabel.class).getText());
            assertTrue(find(panel, "result",
                    JLabel.class).getText().contains(language == 0
                        ? "Result awaiting settlement" : "结果等待结算"));
            assertTrue(find(panel, "result",
                    JLabel.class).getText().contains(language == 0 ? "Human 6" : "玩家 6"));
            assertTrue(find(panel, "community", JLabel.class).getText().contains("8 ♦"));
            assertEquals("--", find(panel, "hole0", JLabel.class).getText());
            for (String name : new String[]{"fold", "check", "call"}) assertFalse(find(panel, name,
                    JButton.class).isEnabled());
            selectLanguage(panel, language == 0 ? "简体中文" : "English");
            assertTrue(find(panel, "result",
                    JLabel.class).getText().contains(language == 1
                        ? "Result awaiting settlement" : "结果等待结算"));
            assertSame(result, session.getResult().orElseThrow());
            assertEquals(21, session.getAcceptedActions().size());
            start(panel, 6);
            assertTrue(session.getResult().isEmpty());
            assertEquals(" ", find(panel, "result", JLabel.class).getText());
            assertTrue(session.getAcceptedActions().isEmpty());
        });
    }

    @ParameterizedTest(name = "UI-PLAY03-{0}: uncontested result without drawing")
    @ValueSource(ints = {0, 1})
    void foldsShowUncontestedResultWithoutPaying(int language) throws InterruptedException,
            InvocationTargetException {
        onEdt(() -> {
            SetupSession session = session(new GameConfig());
            GamePanel panel = panel(session, language);
            start(panel, 6);
            for (int count = 0; count < 5; count++) find(panel, "fold", JButton.class).doClick();
            assertTrue(session.getResult().orElseThrow().isUncontested());
            assertEquals(40, view(session).getRemainingCardCount());
            assertEquals(30, view(session).getPot());
            assertTrue(find(panel, "result",
                    JLabel.class).getText().contains(language == 0
                        ? "wins uncontested" : "其他玩家均弃牌"));
            assertTrue(find(panel, "result",
                    JLabel.class).getText().contains(language == 0 ? "Human 3" : "玩家 3"));
            assertFalse(find(panel, "fold", JButton.class).isEnabled());
        });
    }

    @ParameterizedTest(name = "UI-PLAY04-{0}: all-in runout")
    @ValueSource(ints = {0, 1})
    void oneHumanAndBotsCanReachAnAllInComparison(int language) throws InterruptedException,
            InvocationTargetException {
        onEdt(() -> {
            SetupSession session = session(new GameConfig(20, 10, 20));
            GamePanel panel = panel(session, language);
            start(panel, 1);
            find(panel, "call", JButton.class).doClick();
            assertEquals(GamePhase.SHOWDOWN, view(session).getPhase());
            assertEquals(120, view(session).getPot());
            assertEquals(5, session.getAcceptedActions().size());
            assertEquals(language == 0 ? "All-in" : "全下",
                    find(panel, "seatStatus0", JLabel.class).getText());
            assertEquals(5, view(session).getCommunityCards().size());
            assertTrue(find(panel, "result",
                    JLabel.class).getText().contains(language == 0
                        ? "Result awaiting settlement" : "结果等待结算"));
        });
    }

    @Test
    void selectingAnotherViewerDisablesActionsUntilTheActorIsSelected() throws InterruptedException,
            InvocationTargetException {
        onEdt(() -> {
            SetupSession session = session(new GameConfig());
            GamePanel panel = panel(session, 0);
            start(panel, 6);
            assertEquals(3, view(session).getViewerSeat());
            find(panel, "viewers", JComboBox.class).setSelectedIndex(0);
            for (String name : new String[]{"fold", "check", "call"}) assertFalse(find(panel, name,
                    JButton.class).isEnabled());
            find(panel, "viewers", JComboBox.class).setSelectedIndex(3);
            assertTrue(find(panel, "call", JButton.class).isEnabled());
            assertEquals("--", find(panel, "hole0", JLabel.class).getText());
        });
    }

    @ParameterizedTest(name = "UI-PLAY06-{0}: all action buttons fit with larger fonts")
    @ValueSource(ints = {0, 1})
    void callButtonStaysVisibleInsideTheActionRow(int language) throws InterruptedException,
            InvocationTargetException {
        onEdt(() -> {
            GamePanel panel = panel(session(new GameConfig()), language);
            start(panel, 2);
            for (String name : new String[]{"fold", "check", "call"}) {
                find(panel, name, JButton.class).setFont(new Font(Font.DIALOG, Font.PLAIN, 16));
            }
            panel.setSize(1100, 740);
            layoutTree(panel);
            for (String name : new String[]{"fold", "check", "call"}) {
                JButton button = find(panel, name, JButton.class);
                Container row = button.getParent();
                assertTrue(button.getWidth() > 0 && button.getHeight() > 0);
                assertTrue(button.getX() >= 0 && button.getY() >= 0
                        && button.getX() + button.getWidth() <= row.getWidth()
                        && button.getY() + button.getHeight() <= row.getHeight(),
                        name + " must stay visible inside its action row");
                FontMetrics metrics = button.getFontMetrics(button.getFont());
                int textWidth = metrics.stringWidth(button.getText());
                int requiredWidth = textWidth + button.getInsets().left + button.getInsets().right;
                assertTrue(requiredWidth <= button.getWidth(),
                        name + " label must fit without clipping");
            }
            assertTrue(find(panel, "call", JButton.class).isEnabled());
            assertEquals(language == 0 ? "Call 20" : "跟注 20",
                    find(panel, "call", JButton.class).getText());
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void wagerUsesEngineRangeAndRejectsBadInputWithoutLeavingCardsRevealed(int language)
            throws InterruptedException, InvocationTargetException {
        onEdt(() -> {
            SetupSession session = session(new GameConfig());
            GamePanel panel = panel(session, language);
            start(panel, 6);
            JButton wager = find(panel, "wager", JButton.class);
            JTextField target = find(panel, "wagerTarget", JTextField.class);
            assertEquals(language == 0 ? "Raise" : "加注", wager.getText());
            assertTrue(wager.isEnabled());
            assertTrue(find(panel, "wagerHint", JLabel.class).getText().contains("40"));
            find(panel, "reveal", JButton.class).doClick();
            target.setText("invalid");
            wager.doClick();
            assertTrue(session.getAcceptedActions().isEmpty());
            assertEquals("--", find(panel, "hole0", JLabel.class).getText());
            target.setText("39");
            wager.doClick();
            assertTrue(session.getAcceptedActions().isEmpty());
            target.setText("40");
            wager.doClick();
            assertEquals(40, view(session).getCurrentBet());
            assertEquals(40, view(session).getRoundContribution(3));
            assertEquals(4, view(session).getViewerSeat());
            assertEquals("", target.getText());
            panel.setSize(1100, 740);
            layoutTree(panel);
            assertTrue(wager.getWidth() > 0 && wager.getHeight() > 0);
            assertTrue(target.getWidth() > 0 && target.getHeight() > 0);
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void leaveFoldsTheCurrentHumanAndRemovesTheirPrivateViewer(int language)
            throws InterruptedException, InvocationTargetException {
        onEdt(() -> {
            SetupSession session = session(new GameConfig());
            GamePanel panel = panel(session, language);
            start(panel, 6);
            String leaving = view(session).getPlayers().get(3).getId();
            JTextField target = find(panel, "wagerTarget", JTextField.class);
            target.setText("80");
            find(panel, "reveal", JButton.class).doClick();
            find(panel, "quit", JButton.class).doClick();
            assertTrue(session.hasDeparted(leaving));
            assertEquals("", target.getText());
            assertEquals(leaving, session.getAcceptedActions().get(0).getPlayerId());
            assertEquals(4, view(session).getViewerSeat());
            assertEquals(5, find(panel, "viewers", JComboBox.class).getItemCount());
            assertEquals("--", find(panel, "hole0", JLabel.class).getText());
            for (int i = 0; i < 4; i++) find(panel, "fold", JButton.class).doClick();
            find(panel, "settle", JButton.class).doClick();
            assertEquals(language == 0 ? "Departed" : "已离开",
                    find(panel, "seatStatus3", JLabel.class).getText());
            find(panel, "nextHand", JButton.class).doClick();
            assertEquals(language == 0 ? "Departed" : "已离开",
                    find(panel, "seatStatus3", JLabel.class).getText());
            assertEquals("--", find(panel, "seatCards3", JLabel.class).getText());
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void leavingOutOfTurnAwardsTheUncontestedHandToTheRemainingPlayer(int language)
            throws InterruptedException, InvocationTargetException {
        onEdt(() -> {
            SetupSession session = session(new GameConfig());
            GamePanel panel = panel(session, language);
            start(panel, 6);
            for (int index = 0; index < 3; index++) {
                find(panel, "fold", JButton.class).doClick();
            }
            find(panel, "call", JButton.class).doClick();
            find(panel, "fold", JButton.class).doClick();
            assertEquals(2, view(session).getCurrentActorSeat());
            String quitter = view(session).getPlayers().get(0).getId();
            String winner = view(session).getPlayers().get(2).getId();
            find(panel, "viewers", JComboBox.class).setSelectedIndex(0);
            find(panel, "quit", JButton.class).doClick();
            assertTrue(session.hasDeparted(quitter));
            assertEquals(List.of(winner), session.getResult().orElseThrow().getWinnerIds());
            assertTrue(find(panel, "settle", JButton.class).isEnabled());
            assertFalse(find(panel, "fold", JButton.class).isEnabled());
            assertEquals("--", find(panel, "hole0", JLabel.class).getText());
            find(panel, "settle", JButton.class).doClick();
            assertEquals(980, view(session).getPlayers().get(0).getChipStack());
            assertEquals(1030, view(session).getPlayers().get(2).getChipStack());
            assertEquals(6000, view(session).getPlayers().stream()
                    .mapToLong(player -> player.getChipStack()).sum());
            panel.stopBots();
        });
    }

    @ParameterizedTest
    @CsvSource({"0,0", "0,1", "0,2", "1,0", "1,1", "1,2"})
    void terminalPolicyHandlesZeroOneAndTwoPlayingSeats(int language, int remaining)
            throws InterruptedException, InvocationTargetException {
        onEdt(() -> {
            SetupSession session = session(new GameConfig());
            GamePanel panel = panel(session, language);
            start(panel, 6);
            for (int index = 0; index < 5; index++) {
                find(panel, "fold", JButton.class).doClick();
            }
            find(panel, "settle", JButton.class).doClick();
            for (int seat = 5; seat >= remaining; seat--) {
                find(panel, "viewers", JComboBox.class).setSelectedIndex(seat);
                find(panel, "quit", JButton.class).doClick();
            }
            assertTrue(session.getMatchWinner().isEmpty());
            assertEquals(6000, view(session).getPlayers().stream()
                    .mapToLong(player -> player.getChipStack()).sum());
            assertEquals(5, session.getAcceptedActions().size());
            assertEquals("--", find(panel, "hole0", JLabel.class).getText());
            JButton next = find(panel, "nextHand", JButton.class);
            assertEquals(remaining == 2, next.isEnabled());
            if (remaining == 2) {
                assertEquals(language == 0 ? "Pot paid" : "底池已结算",
                        find(panel, "status", JLabel.class).getText());
                next.doClick();
                assertEquals(1, view(session).getPositions().getDealerSeat());
                assertEquals(1, view(session).getPositions().getSmallBlindSeat());
                assertEquals(0, view(session).getPositions().getBigBlindSeat());
                assertEquals(48, view(session).getRemainingCardCount());
                assertTrue(view(session).getHoleCards().isEmpty());
                assertEquals(6000, view(session).getPot() + view(session).getPlayers().stream()
                        .mapToLong(player -> player.getChipStack()).sum());
            } else {
                assertEquals(language == 0 ? "Match ended without a winner."
                        : "比赛结束，无整场获胜者。", find(panel, "status", JLabel.class).getText());
            }
            panel.stopBots();
        });
    }

    @Test
    void shortAllInHintOffersTheExactTargetAndNoIntermediateRaise()
            throws InterruptedException, InvocationTargetException {
        onEdt(() -> {
            SetupSession session = session(new GameConfig(21, 10, 20));
            GamePanel panel = panel(session, 0);
            start(panel, 6);
            JButton wager = find(panel, "wager", JButton.class);
            JTextField target = find(panel, "wagerTarget", JTextField.class);
            assertTrue(find(panel, "wagerHint",
                    JLabel.class).getText().contains("All-in target: 21"));
            target.setText("22");
            wager.doClick();
            assertTrue(session.getAcceptedActions().isEmpty());
            target.setText("21");
            wager.doClick();
            assertTrue(session.getAcceptedActions().get(0).becameAllIn());
            assertEquals(21, view(session).getCurrentBet());
        });
    }

    private static void layoutTree(Container parent) {
        parent.invalidate();
        parent.doLayout();
        for (Component child : parent.getComponents()) {
            if (child instanceof Container) layoutTree((Container) child);
        }
    }

    private static SetupView view(SetupSession session) {
        return session.getView().orElseThrow();
    }

    private static SetupSession session(GameConfig config) {
        return new SetupSession(new GameInitializer(config, new FirstChoiceRandom(),
                new LastChoiceRandom()));
    }

    private static GamePanel panel(SetupSession session, int language) {
        GamePanel panel = UiBotFixtures.passive(session);
        selectLanguage(panel, language == 0 ? "English" : "简体中文");
        return panel;
    }

    private static void start(GamePanel panel, int humans) {
        find(panel, "humanCount", JTextField.class).setText(Integer.toString(humans));
        find(panel, "start", JButton.class).doClick();
    }

    private static void onEdt(Runnable action) throws InterruptedException,
            InvocationTargetException {
        try {
            SwingUtilities.invokeAndWait(action);
        }
        catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof AssertionError) throw (AssertionError) cause;
            throw failure;
        }
    }

    private static final class FirstChoiceRandom extends Random {
        private static final long serialVersionUID = 1L;
        @Override public int nextInt(int bound) {
            return 0;
        }
    }

    private static final class LastChoiceRandom extends Random {
        private static final long serialVersionUID = 1L;
        @Override public int nextInt(int bound) {
            return bound - 1;
        }
    }
}
