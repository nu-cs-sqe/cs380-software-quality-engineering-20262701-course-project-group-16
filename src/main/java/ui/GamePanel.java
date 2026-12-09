package ui;

import application.BotComputer;
import application.BotController;
import application.BotFailure;
import application.BotWorker;
import application.SetupSession;
import application.SetupView;
import application.TableAccountStore;
import application.TableFunds;
import application.BuyInLimits;
import application.RecoveryService;
import application.ProfileService;
import java.util.Map;
import java.util.LinkedHashMap;
import domain.model.Card;
import domain.model.GamePhase;
import domain.model.GameConfig;
import domain.model.LegalActions;
import domain.model.Player;
import domain.model.PlayerType;
import domain.model.PlayerStatus;
import domain.model.ActionRequest;
import domain.model.ActionType;
import domain.model.ShowdownResult;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.RejectedExecutionException;
import java.util.stream.Collectors;
import java.util.function.Function;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import localization.Localizations;

/** Shared-computer played-hand screen. Construct and use on the Swing event thread. */
public final class GamePanel extends JPanel {
    private static final long serialVersionUID = 1L;
    private static final Color INK = new Color(24, 39, 47);
    private static final Color FELT = new Color(24, 76, 63);
    private static final Color GOLD = new Color(224, 184, 92);
    private final SetupSession session;
    private final BotController bots;
    private final boolean fundedTables;
    private final Localizations messages = Localizations.load();
    private final JComboBox<String> language = named(new JComboBox<>(), "language");
    private String selectedLanguage = messages.defaultLanguage();
    private enum ErrorMessage {
        NONE, INVALID_COUNT, INVALID_ACTION, STORAGE, PROFILE_SELECTION, BUY_IN
    }

    private ErrorMessage errorMessage = ErrorMessage.NONE;
    private final JTextField humanCount = named(new JTextField("1"), "humanCount");
    private final JComboBox<String> viewers = named(new JComboBox<>(), "viewers");
    private final JButton start = named(new JButton(), "start");
    private final JButton reveal = named(new JButton(), "reveal");
    private final JButton hide = named(new JButton(), "hide");
    private final JButton fold = named(new JButton(), "fold");
    private final JButton check = named(new JButton(), "check");
    private final JButton call = named(new JButton(), "call");
    private final JButton quit = named(new JButton(), "quit");
    private final JButton wager = named(new JButton(), "wager");
    private final JTextField wagerTarget = named(new JTextField(), "wagerTarget");
    private final JLabel wagerHint = named(new JLabel(" "), "wagerHint");
    private final JButton settle = named(new JButton(), "settle");
    private final JLabel botStatus = named(new JLabel(" "), "botStatus");
    private final JButton retryBot = named(new JButton(), "retryBot");
    private final JButton nextHand = named(new JButton(), "nextHand");
    private final JButton endTable = named(new JButton(), "endTable");
    private final JButton topUp = named(new JButton(), "topUp");
    private final JTextField topUpAmount = named(new JTextField(7), "topUpAmount");
    private final JLabel funding = named(new JLabel(" "), "tableFunding");
    private final JTabbedPane sections = named(new JTabbedPane(), "sections");
    private final StatisticsPanel statistics = new StatisticsPanel();
    private final JLabel error = named(new JLabel(" "), "error");
    private final JLabel status = named(new JLabel(), "status");
    private final JLabel pot = named(new JLabel(), "pot");
    private final JLabel deck = named(new JLabel(), "deck");
    private final JLabel handoff = named(new JLabel(), "handoff");
    private final JLabel community = named(new JLabel(), "community");
    private final JLabel phase = named(new JLabel(), "phase");
    private final JLabel result = named(new JLabel(" "), "result");
    private final JLabel[] holes = new JLabel[GameConfig.HOLE_CARDS_PER_PLAYER];
    private final JPanel seats = new JPanel(new GridLayout(2, 3, 12, 12));
    private final List<Player> humanViewers = new ArrayList<>();
    private boolean rendering;
    private boolean profileBusy;
    private boolean settlementBusy;
    private boolean tableEnded;
    private final List<ProfilePanel> profiles;
    private Map<String, String> matchNames = Map.of();

    public GamePanel(SetupSession session) {
        this(session, List.of(), Optional.empty(), changed -> liveBots(session, changed));
    }

    /** Connects the desktop to local authenticated profiles. */
    public GamePanel(SetupSession session, ProfileService profiles) {
        this(session, List.of(profiles), Optional.empty(), changed -> liveBots(session, changed));
    }

    public GamePanel(SetupSession session, ProfileService profiles, TableAccountStore store) {
        this(session, List.of(profiles), Optional.of(store), changed -> liveBots(session, changed));
    }

    public GamePanel(SetupSession session, ProfileService profiles, TableAccountStore store,
            RecoveryService recovery) {
        this(session, profiles, store, recovery, changed -> liveBots(session, changed));
    }

    GamePanel(SetupSession session, ProfileService profiles, TableAccountStore store,
            RecoveryService recovery, Function<Runnable, BotController> factory) {
        this(session, profiles, store, factory);
        this.profiles.forEach(profile -> profile.enableRecovery(recovery,
                session::canRecoverAccount, this::applyRecoveredBalance));
    }

    private void applyRecoveredBalance(String accountId, long balance) {
        try {
            session.applyRecoveredBalance(accountId, balance);
        } catch (IllegalArgumentException | IllegalStateException invalid) {
            errorMessage = ErrorMessage.INVALID_ACTION;
        }
        refresh();
    }

    GamePanel(SetupSession session, Function<Runnable, BotController> factory) {
        this(session, List.of(), Optional.empty(), factory);
    }

    GamePanel(SetupSession session, ProfileService profiles,
            Function<Runnable, BotController> factory) {
        this(session, List.of(profiles), Optional.empty(), factory);
    }

    GamePanel(SetupSession session, ProfileService profiles, TableAccountStore store,
            Function<Runnable, BotController> factory) {
        this(session, List.of(profiles), Optional.of(store), factory);
    }

    private GamePanel(SetupSession session, List<ProfileService> services,
            Optional<TableAccountStore> store,
            Function<Runnable, BotController> factory) {
        this.session = session;
        fundedTables = store.isPresent();
        bots = factory.apply(this::refresh);
        profiles = services.stream()
                .map(service -> new ProfilePanel(service, messages, fundedTables,
                        this::profileBusy, this::profilesChanged))
                .collect(Collectors.toUnmodifiableList());
        bindSetupControls(store);
        bindPrivateControls();
        bindActionControls();
        bindProgressionControls();
        setPreferredSize(new Dimension(1100, 740));
        buildScreen();
        profiles.forEach(ProfilePanel::loadProfiles);
    }

    private static BotController liveBots(SetupSession session, Runnable changed) {
        return new BotController(session,
                BotWorker.background(new BotComputer()::decide, SwingUtilities::invokeLater),
                changed);
    }

    private void bindSetupControls(Optional<TableAccountStore> store) {
        for (String tag : messages.languages()) {
            language.addItem(messages.languageName(tag));
        }
        language.setSelectedIndex(messages.languages().indexOf(selectedLanguage));
        language.addActionListener(event -> changeLanguage());
        start.addActionListener(event -> startGame(store));
        humanCount.addActionListener(event -> startGame(store));
    }

    private void changeLanguage() {
        if (!rendering && language.getSelectedIndex() >= 0) {
            selectedLanguage = messages.languages().get(language.getSelectedIndex());
            session.hideCards();
            buildScreen();
        }
    }

    private void bindPrivateControls() {
        viewers.addActionListener(event -> {
            if (!rendering && !tableBusy() && viewers.getSelectedIndex() >= 0) {
                session.selectViewer(humanViewers.get(viewers.getSelectedIndex()).getId());
                refresh();
            }
        });
        reveal.addActionListener(event -> {
            if (!tableBusy()) {
                session.revealCards();
                refresh();
            }
        });
        hide.addActionListener(event -> hidePrivateCards());
        sections.addChangeListener(event -> {
            if (!rendering) {
                hidePrivateCards();
            }
        });
    }

    private void bindActionControls() {
        fold.addActionListener(event -> submitAction(ActionType.FOLD));
        check.addActionListener(event -> submitAction(ActionType.CHECK));
        call.addActionListener(event -> submitAction(ActionType.CALL));
        wager.addActionListener(event -> submitWager());
        wagerTarget.addActionListener(event -> submitWager());
    }

    private void bindProgressionControls() {
        quit.addActionListener(event -> advanceHand(this::leaveMatch));
        settle.addActionListener(event -> requestSettlement());
        nextHand.addActionListener(event -> {
            if (nextHand.isEnabled()) {
                advanceHand(session::nextHand);
            }
        });
        endTable.addActionListener(event -> advanceHand(this::closeFundedTable));
        topUp.addActionListener(event -> advanceHand(this::addTableChips));
        topUpAmount.addActionListener(event -> {
            if (topUp.isEnabled()) {
                advanceHand(this::addTableChips);
            }
        });
        retryBot.addActionListener(event -> {
            if (tableBusy()) {
                return;
            }
            session.hideCards();
            errorMessage = ErrorMessage.NONE;
            bots.advance();
            refresh();
        });
    }

    /** Cancels pending computation and releases the worker when the window closes. */
    public void stopBots() {
        bots.close();
    }

    private void profileBusy(boolean busy) {
        profileBusy = busy;
        session.hideCards();
        putClientProperty("profileBusy", busy);
        refresh();
    }

    boolean isSavingHand() {
        return settlementBusy;
    }

    private boolean tableBusy() {
        return profileBusy || settlementBusy;
    }

    private void profilesChanged() {
        if (!profiles.isEmpty()) {
            humanCount.setText(Integer.toString(profiles.get(0).humanCount()));
        }
        refresh();
    }

    /** Conceals the selected hand, including when the containing window loses focus. */
    public void hidePrivateCards() {
        profiles.forEach(ProfilePanel::clearPasswords);
        session.hideCards();
        refresh();
    }

    private void buildScreen() {
        rendering = true;
        try {
            removeAll();
            setLocale(messages.locale(selectedLanguage));
            putClientProperty("windowTitle", text("title"));
            setLayout(new BorderLayout(18, 18));
            setBackground(INK);
            setBorder(BorderFactory.createEmptyBorder(20, 22, 20, 22));
            add(buildHeader(), BorderLayout.NORTH);
            add(buildSidebar(), BorderLayout.WEST);
            int selectedTab = sections.getSelectedIndex();
            sections.removeAll();
            profiles.forEach(profile -> {
                profile.language(selectedLanguage);
                sections.addTab(text("profile.tab"), profile);
            });
            sections.addTab(text("table.title"), buildTable());
            sections.addTab(text("stats.title"), statistics);
            sections.setSelectedIndex(Math.max(0,
                    Math.min(selectedTab, sections.getTabCount() - 1)));
            add(sections, BorderLayout.CENTER);
        } finally {
            rendering = false;
        }
        refresh();
    }

    private JPanel buildHeader() {
        JPanel header = transparent(new BorderLayout());
        JLabel title = label(text("title"), 27, Color.WHITE);
        header.add(title, BorderLayout.WEST);
        JPanel languageChoice = transparent(new FlowLayout(FlowLayout.RIGHT));
        languageChoice.add(label(text("language"), 14, Color.WHITE));
        language.getAccessibleContext().setAccessibleName(text("language"));
        languageChoice.add(language);
        header.add(languageChoice, BorderLayout.EAST);
        return header;
    }

    private JPanel buildSidebar() {
        JPanel sidebar = new JPanel();
        sidebar.setLayout(new BoxLayout(sidebar, BoxLayout.Y_AXIS));
        sidebar.setBackground(new Color(244, 246, 244));
        sidebar.setBorder(BorderFactory.createEmptyBorder(20, 18, 20, 18));
        sidebar.setPreferredSize(new Dimension(285, 600));
        addSetupControls(sidebar);
        sidebar.add(Box.createVerticalStrut(20));
        addPrivateControls(sidebar);
        sidebar.add(Box.createVerticalStrut(10));
        addActionControls(sidebar);
        sidebar.add(Box.createVerticalGlue());
        addRow(sidebar, new JLabel(wrapped(text("privacyNote"))));
        return sidebar;
    }

    private void addSetupControls(JPanel sidebar) {
        addRow(sidebar, label(text("setup"), 21, INK));
        addRow(sidebar, new JLabel(text("humanCount")));
        humanCount.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        humanCount.getAccessibleContext().setAccessibleName(text("humanCount"));
        humanCount.setEditable(profiles.isEmpty());
        if (!profiles.isEmpty()) {
            humanCount.setText(Integer.toString(profiles.get(0).humanCount()));
        }
        addRow(sidebar, humanCount);
        addRow(sidebar, new JLabel(text("botsFill")));
        start.setText(text("start"));
        start.getAccessibleContext().setAccessibleName(text("start"));
        JPanel matchControls = transparent(new GridLayout(1, 2, 5, 0));
        quit.setText(text(fundedTables ? "table.leave" : "quit"));
        matchControls.add(start);
        matchControls.add(quit);
        addRow(sidebar, matchControls);
        error.setForeground(new Color(159, 34, 34));
        error.setFont(new Font(Font.DIALOG, Font.PLAIN, 12));
        addRow(sidebar, error);
    }

    private void addPrivateControls(JPanel sidebar) {
        addRow(sidebar, label(text("privateHand"), 21, INK));
        viewers.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        viewers.getAccessibleContext().setAccessibleName(text("privateHand"));
        addRow(sidebar, viewers);
        addRow(sidebar, handoff);
        addRow(sidebar, buildPrivateCards());
        JPanel privacy = transparent(new FlowLayout(FlowLayout.LEFT, 5, 0));
        reveal.setText(text("reveal"));
        hide.setText(text("hide"));
        privacy.add(reveal); privacy.add(hide);
        addRow(sidebar, privacy);
    }

    private JPanel buildPrivateCards() {
        JPanel hand = transparent(new FlowLayout(FlowLayout.LEFT, 8, 8));
        for (int i = 0; i < 2; i++) {
            holes[i] = named(new JLabel("--", JLabel.CENTER), "hole" + i);
            holes[i].setOpaque(true);
            holes[i].setBackground(Color.WHITE);
            holes[i].setFont(new Font(Font.DIALOG, Font.BOLD, 25));
            holes[i].setPreferredSize(new Dimension(98, 115));
            holes[i].setBorder(BorderFactory.createLineBorder(new Color(190, 200, 192)));
            hand.add(holes[i]);
        }
        return hand;
    }

    private void addActionControls(JPanel sidebar) {
        addRow(sidebar, label(text("actions"), 18, INK));
        fold.setText(text("fold"));
        check.setText(text("check"));
        call.setText(text("call", 0));
        JPanel actions = transparent(new GridLayout(1, 3, 5, 0));
        for (JButton action : List.of(fold, check, call)) {
            action.setMargin(new Insets(2, 4, 2, 4));
        }
        actions.add(fold); actions.add(check); actions.add(call);
        addRow(sidebar, actions);
        JPanel wagerEntry = transparent(new GridLayout(1, 2, 5, 0));
        wagerTarget.getAccessibleContext().setAccessibleName(text("wager.target"));
        wagerEntry.add(wagerTarget);
        wagerEntry.add(wager);
        addRow(sidebar, wagerEntry);
        addRow(sidebar, wagerHint);
    }

    private JPanel buildTable() {
        JPanel table = new JPanel(new BorderLayout(14, 20));
        table.setBackground(FELT);
        table.setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));
        table.add(buildSummary(), BorderLayout.NORTH);
        seats.setOpaque(false);
        table.add(seats, BorderLayout.CENTER);
        table.add(buildFooter(), BorderLayout.SOUTH);
        return table;
    }

    private JPanel buildSummary() {
        JPanel summary = transparent(new GridLayout(3, 1, 0, 8));
        status.setForeground(Color.WHITE);
        status.setFont(new Font(Font.DIALOG, Font.BOLD, 18));
        summary.add(status);
        pot.setForeground(GOLD); pot.setFont(new Font(Font.DIALOG, Font.BOLD, 18));
        summary.add(pot);
        deck.setForeground(Color.WHITE); summary.add(deck);
        return summary;
    }

    private JPanel buildFooter() {
        JPanel footer = transparent(new GridLayout(5, 1, 0, 8));
        community.setForeground(Color.WHITE);
        community.setFont(new Font(Font.DIALOG, Font.BOLD, 16));
        phase.setForeground(Color.WHITE);
        result.setForeground(GOLD);
        footer.add(community);
        footer.add(phase);
        footer.add(result);
        footer.add(buildProgressionControls());
        footer.add(label(text("preview"), 13, new Color(224, 232, 226)));
        return footer;
    }

    private JPanel buildProgressionControls() {
        JPanel controls = transparent(new FlowLayout(FlowLayout.LEFT, 10, 0));
        settle.setText(text("settle"));
        nextHand.setText(text("nextHand"));
        controls.add(settle);
        controls.add(nextHand);
        addFundingControls(controls);
        botStatus.setForeground(Color.WHITE);
        retryBot.setText(text("bot.retry"));
        controls.add(botStatus);
        controls.add(retryBot);
        return controls;
    }

    private void addFundingControls(JPanel controls) {
        topUp.setText(text("table.topUp"));
        endTable.setText(text("table.close"));
        topUpAmount.getAccessibleContext().setAccessibleName(text("table.topUp"));
        funding.setForeground(Color.WHITE);
        controls.add(topUpAmount);
        controls.add(topUp);
        controls.add(endTable);
        controls.add(funding);
    }

    private void closeFundedTable() {
        session.endTable();
        tableEnded = true;
    }

    private void addTableChips() {
        String id = selectedAccountId().orElseThrow(IllegalStateException::new);
        session.addTableChips(id, Long.parseLong(topUpAmount.getText().trim()));
        topUpAmount.setText("");
    }

    private Optional<String> selectedAccountId() {
        Map<String, String> ids = session.getProfileIds();
        return session.getView().map(view -> view.getPlayers().get(view.getViewerSeat()).getId())
                .filter(ids::containsKey).map(ids::get);
    }

    private void advanceHand(Runnable operation) {
        if (tableBusy()) {
            return;
        }
        bots.cancel();
        session.hideCards();
        try {
            operation.run();
            errorMessage = ErrorMessage.NONE;
            profiles.forEach(ProfilePanel::refreshLifetime);
        } catch (IllegalArgumentException | IllegalStateException invalid) {
            errorMessage = ErrorMessage.INVALID_ACTION;
        }
        bots.advance();
        refresh();
    }

    private void requestSettlement() {
        if (tableBusy() || !settle.isEnabled()) {
            return;
        }
        bots.cancel();
        session.hideCards();
        errorMessage = ErrorMessage.NONE;
        setSettlementBusy(true);
        try {
            session.settleHand(GamePanel::runSettlementSave, SwingUtilities::invokeLater,
                    saved -> finishSettlement(saved ? ErrorMessage.NONE : ErrorMessage.STORAGE));
        } catch (IllegalArgumentException | IllegalStateException invalid) {
            finishSettlement(ErrorMessage.INVALID_ACTION);
        } catch (RejectedExecutionException unavailable) {
            finishSettlement(ErrorMessage.STORAGE);
        }
    }

    private static void runSettlementSave(Runnable save) {
        new SwingWorker<Boolean, Void>() {
            @Override protected Boolean doInBackground() {
                save.run();
                return true;
            }
        }.execute();
    }

    private void finishSettlement(ErrorMessage outcome) {
        errorMessage = outcome;
        settlementBusy = false;
        profiles.forEach(profile -> profile.settlementBusy(false));
        if (outcome == ErrorMessage.NONE) {
            profiles.forEach(ProfilePanel::refreshLifetime);
        }
        refresh();
        putClientProperty("settlementBusy", false);
    }

    private void setSettlementBusy(boolean busy) {
        settlementBusy = busy;
        profiles.forEach(profile -> profile.settlementBusy(busy));
        refresh();
        putClientProperty("settlementBusy", busy);
    }

    private void leaveMatch() {
        SetupView view = session.getView().orElseThrow();
        session.quit(view.getPlayers().get(view.getViewerSeat()).getId());
        wagerTarget.setText("");
    }

    private void submitWager() {
        if (wager.isEnabled()) {
            session.getLegalActions().getWager()
                    .ifPresent(limits -> submitAction(limits.getType()));
        }
    }

    private void startGame(Optional<TableAccountStore> accountStore) {
        if (tableBusy()) {
            return;
        }
        session.hideCards();
        profiles.forEach(ProfilePanel::clearPasswords);
        if (accountStore.isPresent()) {
            ProfilePanel profile = profiles.get(0);
            TableAccountStore store = accountStore.orElseThrow();
            errorMessage = ErrorMessage.NONE;
            profile.loadTableBalances(store, balances ->
                    startFundedTable(profile, store, balances));
            return;
        }
        startAndRefresh(this::startSelectedMatch, profiles.isEmpty()
                ? ErrorMessage.INVALID_COUNT : ErrorMessage.PROFILE_SELECTION);
    }

    private void startFundedTable(ProfilePanel profile, TableAccountStore store,
            Map<String, Long> balances) {
        startAndRefresh(() -> {
            profile.startTable(session, store, balances);
            rememberProfileNames(profile);
        }, ErrorMessage.BUY_IN);
    }

    private void startAndRefresh(Runnable startOperation, ErrorMessage failure) {
        bots.cancel();
        try {
            startOperation.run();
            tableEnded = false;
            wagerTarget.setText("");
            topUpAmount.setText("");
            errorMessage = ErrorMessage.NONE;
            sections.setSelectedIndex(profiles.isEmpty() ? 0 : 1);
        } catch (IllegalArgumentException | IllegalStateException invalid) {
            errorMessage = failure;
        }
        bots.advance();
        refresh();
    }

    private void startSelectedMatch() {
        if (profiles.isEmpty()) {
            session.start(Integer.parseInt(humanCount.getText().trim()));
            matchNames = Map.of();
        } else {
            ProfilePanel profile = profiles.get(0);
            profile.startMatch(session);
            rememberProfileNames(profile);
        }
    }

    private void rememberProfileNames(ProfilePanel profile) {
        Map<String, String> names = profile.profileNames();
        Map<String, String> players = new LinkedHashMap<>();
        session.getProfileIds().forEach((player, id) -> players.put(player, names.get(id)));
        matchNames = Map.copyOf(players);
    }

    private void submitAction(ActionType type) {
        if (tableBusy()) {
            return;
        }
        Optional<SetupView> display = session.getView();
        if (display.isEmpty() || display.orElseThrow().getCurrentActorSeat() < 0) {
            return;
        }
        SetupView view = display.orElseThrow();
        bots.cancel();
        try {
            String actor = view.getPlayers().get(view.getCurrentActorSeat()).getId();
            session.hideCards();
            ActionRequest request = requestedAction(actor, type);
            session.submitAction(request);
            wagerTarget.setText("");
            errorMessage = ErrorMessage.NONE;
        } catch (IllegalArgumentException | IllegalStateException
                | UnsupportedOperationException invalid) {
            errorMessage = ErrorMessage.INVALID_ACTION;
        }
        bots.advance();
        refresh();
    }

    private ActionRequest requestedAction(String actor, ActionType type) {
        return type == ActionType.BET || type == ActionType.RAISE
                ? new ActionRequest(actor, type, Long.parseLong(wagerTarget.getText().trim()))
                : new ActionRequest(actor, type);
    }

    private void refresh() {
        rendering = true;
        try {
            error.setText(errorText());
            Optional<SetupView> view = session.getView();
            rebuildSeatPanels(view);
            rebuildHumanSelector(view);
            renderHumanControlAvailability(view);
            if (view.isPresent()) {
                showMatch(view.orElseThrow());
            } else {
                showWaitingTable();
            }
            renderActions(view);
            renderBotStatus();
            settle.setEnabled(session.getResult().isPresent() && session.getSettlement().isEmpty());
            nextHand.setEnabled(canDealNextHand());
            renderFundingControls();
            statistics.render(view.map(SetupView::getPlayers).orElseGet(List::of),
                    session.getStatistics(), matchNames, messages, selectedLanguage);
            start.setEnabled(!tableBusy() && (profiles.isEmpty()
                    || profiles.get(0).humanCount() > 0));
            if (tableBusy()) {
                for (JComponent control : List.of(viewers, reveal, hide, fold, check, call,
                        quit, wager, wagerTarget, settle, nextHand, humanCount, retryBot)) {
                    control.setEnabled(false);
                }
            } else {
                humanCount.setEnabled(true);
            }
            handoff.setMaximumSize(new Dimension(Integer.MAX_VALUE,
                    handoff.getPreferredSize().height));
        } finally {
            rendering = false;
        }
        revalidate();
        repaint();
    }

    private void rebuildSeatPanels(Optional<SetupView> view) {
        seats.removeAll();
        for (int seat = 0; seat < GameConfig.SEAT_COUNT; seat++) {
            seats.add(seatPanel(seat, view));
        }
    }

    private void rebuildHumanSelector(Optional<SetupView> display) {
        viewers.removeAllItems();
        humanViewers.clear();
        if (display.isEmpty()) {
            return;
        }
        SetupView view = display.orElseThrow();
        for (Player player : view.getPlayers()) {
            if (isAvailableHuman(player)) {
                humanViewers.add(player);
                viewers.addItem(ProfilePanel.labelText(playerName(player)));
                if (player.getSeat() == view.getViewerSeat()) {
                    viewers.setSelectedIndex(humanViewers.size() - 1);
                }
            }
        }
    }

    private void renderHumanControlAvailability(Optional<SetupView> view) {
        boolean hasViewer = view.filter(this::hasHumanViewer).isPresent();
        viewers.setEnabled(hasViewer);
        reveal.setEnabled(hasViewer);
        quit.setEnabled(hasViewer);
    }

    private void renderFundingControls() {
        Map<String, TableFunds> funds = session.getTableFunds();
        if (fundedTables) {
            Map<String, Long> net = session.getSessionNetChanges();
            profiles.forEach(profile -> profile.updateTableFunds(
                    tableEnded ? Map.of() : funds, net));
        }
        boolean hasTable = !funds.isEmpty();
        topUp.setVisible(hasTable);
        topUpAmount.setVisible(hasTable);
        endTable.setVisible(hasTable);
        funding.setVisible(hasTable);
        Optional<TableFunds> selected = selectedAccountId().filter(funds::containsKey)
                .map(funds::get);
        long maximum = selected.map(TableFunds::getMaximumTopUp).orElse(0L);
        boolean canTopUp = !tableBusy() && maximum > 0;
        topUp.setEnabled(canTopUp);
        topUpAmount.setEnabled(canTopUp);
        endTable.setEnabled(hasTable && !tableBusy() && !tableEnded
                && session.getSettlement().isPresent());
        funding.setText(selected.map(this::fundingText).orElse(" "));
    }

    private boolean canDealNextHand() {
        if (!session.canStartNextHand()) {
            return false;
        }
        Map<String, TableFunds> funds = session.getTableFunds();
        return funds.isEmpty() || funds.values().stream().anyMatch(
                account -> account.getTableChips() > 0);
    }

    private String fundingText(TableFunds funds) {
        if (!tableEnded && funds.getMaximumTopUp() > 0) {
            return text("table.topUp.range", funds.getMinimumTopUp(), funds.getMaximumTopUp());
        }
        if (!tableEnded && session.getSettlement().isPresent() && funds.needsRecovery()) {
            return text("table.recoveryNeeded", BuyInLimits.MINIMUM);
        }
        return " ";
    }

    private String errorText() {
        switch (errorMessage) {
            case INVALID_COUNT:
                return text("invalidCount");
            case INVALID_ACTION:
                return text("invalidAction");
            case STORAGE:
                return wrapped(text("profile.storageError"));
            case PROFILE_SELECTION:
                return wrapped(text("profile.selectHumans"));
            case BUY_IN:
                return wrapped(text("table.buyIn.error", BuyInLimits.MINIMUM));
            default:
                return bots.getFailure().map(reason -> text(reason == BotFailure.TIMED_OUT
                        ? "bot.timeout" : "bot.failed")).orElse(" ");
        }
    }

    private void renderBotStatus() {
        botStatus.setText(bots.isThinking() ? text("bot.thinking") : " ");
        retryBot.setVisible(bots.getFailure().isPresent());
        retryBot.setEnabled(!bots.isThinking() && bots.getFailure().isPresent());
    }

    private boolean hasHumanViewer(SetupView view) {
        return isAvailableHuman(view.getPlayers().get(view.getViewerSeat()));
    }

    private boolean isAvailableHuman(Player player) {
        return player.getType() == PlayerType.HUMAN && !session.hasDeparted(player.getId());
    }

    private void showMatch(SetupView view) {
        hide.setEnabled(!view.getHoleCards().isEmpty());
        int actor = view.getCurrentActorSeat();
        status.setText(actor >= 0 ? text("currentActor", playerName(view.getPlayers().get(actor)))
                : completionText());
        pot.setText(text("pot", view.getPot()));
        deck.setText(text("deck", view.getRemainingCardCount()));
        handoff.setText(wrapped(hasHumanViewer(view)
                ? text("handoff", playerName(view.getPlayers().get(view.getViewerSeat())))
                : text("private.none")));
        showHoleCards(view.getHoleCards());
        showBoardAndResult(view);
    }

    private void showBoardAndResult(SetupView view) {
        community.setText(view.getCommunityCards().isEmpty() ? text("community")
                : text("communityDealt", view.getCommunityCards().stream()
                        .map(GamePanel::cardText).collect(Collectors.joining("   "))));
        phase.setText(text("phase." + view.getPhase().name()));
        result.setText(ProfilePanel.labelText(session.getResult()
                .map(comparison -> resultText(comparison, view)).orElse(" ")));
    }

    private void showWaitingTable() {
        hide.setEnabled(false);
        status.setText(text("waiting"));
        pot.setText(text("pot", 0));
        deck.setText(text("notDealt"));
        handoff.setText(wrapped(text("startHint")));
        community.setText(text("community"));
        phase.setText(" ");
        result.setText(" ");
        showHoleCards(List.of());
    }

    private void renderActions(Optional<SetupView> display) {
        int actor = display.map(SetupView::getCurrentActorSeat).orElse(-1);
        boolean mayAct = display.filter(view -> actor >= 0 && view.getViewerSeat() == actor
                && view.getPlayers().get(actor).getType() == PlayerType.HUMAN).isPresent();
        LegalActions options = session.getLegalActions();
        fold.setText(text("fold"));
        check.setText(text("check"));
        call.setText(text("call", options.getCallCost()));
        fold.setEnabled(mayAct && options.getActions().contains(ActionType.FOLD));
        check.setEnabled(mayAct && options.getActions().contains(ActionType.CHECK));
        call.setEnabled(mayAct && options.getActions().contains(ActionType.CALL));
        renderWager(mayAct ? options.getWager() : Optional.empty());
    }

    private void renderWager(Optional<LegalActions.Wager> limits) {
        wager.setEnabled(limits.isPresent());
        wagerTarget.setEnabled(limits.isPresent());
        wager.setText(text(limits.filter(item -> item.getType() == ActionType.RAISE).isPresent()
                ? "raise" : "bet"));
        wagerHint.setText(limits.map(this::wagerHintText).orElse(" "));
    }

    private String wagerHintText(LegalActions.Wager limits) {
        if (limits.getShortAllInTarget().isPresent()) {
            return wrapped(text("wager.short", limits.getShortAllInTarget().getAsLong()));
        }
        return wrapped(text("wager.range", limits.getMinimumFullTarget().orElseThrow(),
                limits.getMaximumTarget()));
    }

    private String resultText(ShowdownResult comparison, SetupView view) {
        String winners = comparison.getWinnerIds().stream()
                .map(id -> view.getPlayers().stream()
                        .filter(player -> player.getId().equals(id)).findFirst().orElseThrow())
                .map(this::playerName).collect(Collectors.joining(", "));
        return text(comparison.isUncontested()
                        ? "result.inline.uncontested" : "result.inline.contested",
                winners, completionText());
    }

    private String completionText() {
        if (settlementBusy) {
            return text("result.saving");
        }
        if (session.getMatchWinner().isPresent()) {
            return text("match.winner", playerName(session.getMatchWinner().orElseThrow()));
        }
        if (session.getSettlement().isEmpty()) {
            return text("result.awaitingSettlement");
        }
        if (!session.getTableFunds().isEmpty() || tableEnded) {
            return text(tableEnded ? "table.closed" : "result.paid");
        }
        return text(session.canStartNextHand() ? "result.paid" : "match.ended");
    }

    private JPanel seatPanel(int seat, Optional<SetupView> view) {
        Optional<Player> player = view.map(match -> match.getPlayers().get(seat));
        boolean acting = view.map(match -> seat == match.getCurrentActorSeat()).orElse(false);
        JPanel panel = new JPanel(new GridLayout(5, 1, 0, 6));
        panel.setBackground(new Color(237, 242, 236));
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(acting ? GOLD : new Color(120, 153, 136),
                        acting ? 3 : 1),
                BorderFactory.createEmptyBorder(12, 10, 12, 10)));
        String name = player.map(this::playerName).orElseGet(() -> text("seat", seat + 1));
        String stack = player.map(person -> text("chips", person.getChipStack())).orElse("--");
        panel.add(named(label(name, 17, INK), "seatName" + seat));
        panel.add(named(new JLabel(stack), "seatStack" + seat));
        panel.add(new JLabel(view.map(match -> seatRole(seat, match)).orElse(" ")));
        String playerStatus = view.map(match -> text("status." + seatStatus(match, seat).name()))
                .orElse("--");
        panel.add(named(new JLabel(playerStatus), "seatStatus" + seat));
        String cardBacks = view.filter(match -> wasDealt(match.getStatuses().get(seat)))
                .isPresent() ? "▧  ▧" : "--";
        panel.add(named(label(cardBacks, 25, FELT), "seatCards" + seat));
        return panel;
    }

    private PlayerStatus seatStatus(SetupView view, int seat) {
        if (view.getPhase() == GamePhase.COMPLETION
                && session.hasDeparted(view.getPlayers().get(seat).getId())) {
            return PlayerStatus.DEPARTED;
        }
        return view.getStatuses().get(seat);
    }

    private static boolean wasDealt(PlayerStatus status) {
        return status != PlayerStatus.ELIMINATED && status != PlayerStatus.DEPARTED;
    }

    private void showHoleCards(List<Card> cards) {
        for (int i = 0; i < holes.length; i++) {
            if (cards.isEmpty()) {
                holes[i].setText("--");
                holes[i].setForeground(INK);
            } else {
                Card card = cards.get(i);
                holes[i].setText(cardText(card));
                boolean red = card.getSuit() == domain.model.Suit.HEARTS
                        || card.getSuit() == domain.model.Suit.DIAMONDS;
                holes[i].setForeground(red ? new Color(175, 40, 40) : INK);
            }
        }
    }

    private String seatRole(int seat, SetupView view) {
        var positions = view.getPositions();
        if (seat == positions.getBigBlindSeat()) {
            return text("bigBlind");
        }
        boolean dealer = seat == positions.getDealerSeat();
        boolean smallBlind = seat == positions.getSmallBlindSeat();
        if (dealer && smallBlind) {
            return text("dealer") + " / " + text("smallBlind");
        }
        if (dealer) {
            return text("dealer");
        }
        return smallBlind ? text("smallBlind") : " ";
    }

    private String playerName(Player player) {
        return matchNames.getOrDefault(player.getId(),
                text(player.getType() == PlayerType.HUMAN ? "human" : "bot", player.getSeat() + 1));
    }

    private String text(String key, Object... arguments) {
        return messages.text(selectedLanguage, key, arguments);
    }

    private static String cardText(Card card) {
        String rank;
        switch (card.getRank()) {
            case ACE: rank = "A"; break;
            case KING: rank = "K"; break;
            case QUEEN: rank = "Q"; break;
            case JACK: rank = "J"; break;
            default: rank = Integer.toString(card.getRank().ordinal() + 2);
        }
        String suit;
        switch (card.getSuit()) {
            case HEARTS: suit = "♥"; break;
            case DIAMONDS: suit = "♦"; break;
            case CLUBS: suit = "♣"; break;
            default: suit = "♠";
        }
        return rank + " " + suit;
    }

    private static String wrapped(String text) {
        return "<html><div style=\"width: 180px\">" + ProfilePanel.escape(text) + "</div></html>";
    }

    private static void addRow(JPanel parent, JComponent child) {
        child.setAlignmentX(LEFT_ALIGNMENT);
        child.setMaximumSize(new Dimension(Integer.MAX_VALUE, child.getPreferredSize().height));
        parent.add(child);
        parent.add(Box.createVerticalStrut(10));
    }
    private static JLabel label(String text, int size, Color color) {
        JLabel label = new JLabel(ProfilePanel.labelText(text));
        label.setFont(new Font(Font.DIALOG, Font.BOLD, size));
        label.setForeground(color);
        return label;
    }
    private static JPanel transparent(java.awt.LayoutManager layout) {
        JPanel panel = new JPanel(layout); panel.setOpaque(false); return panel;
    }
    private static <T extends JComponent> T named(T component, String name) {
        component.setName(name); return component;
    }
}
