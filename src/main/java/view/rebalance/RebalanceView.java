package view.rebalance;

import interface_adapter.account.LoggedInState;
import interface_adapter.account.LoggedInViewModel;
import interface_adapter.rebalance.DriftTableRow;
import interface_adapter.rebalance.RebalanceController;
import interface_adapter.rebalance.RebalanceState;
import interface_adapter.rebalance.RebalanceViewModel;
import interface_adapter.rebalance.TradeTableRow;
import view.common.AppStyle;
import view.common.SessionTask;
import view.common.CardPanel;
import view.common.StyledButton;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The Rebalancing Planner screen (UC5).
 *
 * <p>Layout, top to bottom: a header; a form for the target allocation and
 * drift threshold; then the results: three summary cards, a verdict, a table
 * comparing current and target weights, and the suggested trades.</p>
 *
 * <p>Like every View, it only reads input, calls the controller, and displays
 * the state in its ViewModel. It uses the shared look in {@code view.common}
 * so it matches the other screens.</p>
 *
 * <p>Accessibility: every result is shown as text; drift statuses and trade
 * sides are written in words, so colour is never the only signal.</p>
 */
public class RebalanceView extends JPanel {
    /** Asset classes the user can target: what is shown, and the name sent to the use case. */
    private static final String[] CLASS_LABELS = {"Stocks", "Bonds", "Commodities", "Cash"};
    private static final String[] CLASS_NAMES = {"STOCK", "BOND", "COMMODITY", "CASH"};
    private static final double[] DEFAULT_TARGETS = {60, 30, 0, 10};

    private static final String[] DRIFT_COLUMNS = {"Asset class", "Current", "Target", "Drift", "Status"};
    private static final String[] CLASS_TRADE_COLUMNS = {"Action", "Asset class", "Amount"};
    private static final String[] HOLDING_TRADE_COLUMNS = {"Action", "Ticker", "Asset class", "Shares", "Amount"};
    private static final int ROW_HEIGHT = 30;

    private static final String RESULTS_CARD = "results";
    private static final String EMPTY_CARD = "empty";
    private static final String TRADES_CARD = "trades";
    private static final String NO_TRADES_CARD = "noTrades";
    private static final String NO_RESULTS = "Enter your target mix, then press Plan rebalance.";
    private static final String LOGGED_OUT = "Log in to plan a rebalance of your portfolio.";

    private final RebalanceController controller;
    private final RebalanceViewModel viewModel;
    private final LoggedInViewModel loggedInViewModel;
    private final SessionTask marketTask;

    private final JLabel userLabel = new JLabel(" ");

    private final JTextField[] targetFields = new JTextField[CLASS_NAMES.length];
    private final JTextField thresholdField = new JTextField(5);
    private final JLabel totalLabel = new JLabel(" ");
    private final JButton planButton = new StyledButton("Plan rebalance", true);
    private final JButton resetButton = new StyledButton("Reset", false);
    private final JLabel messageLabel = new JLabel(" ");

    private final JLabel totalValueLabel = new JLabel("-");
    private final JLabel thresholdLabel = new JLabel("-");
    private final JLabel classesToAdjustLabel = new JLabel("-");
    private final JLabel classesToAdjustNote = new JLabel(" ");
    private final JLabel verdictBadge = new JLabel(" ");
    private final JTextArea verdictText = new JTextArea();
    private final JLabel warningLabel = new JLabel(" ");

    private final DefaultTableModel driftModel = readOnlyModel(DRIFT_COLUMNS);
    private final JTable driftTable = new JTable(driftModel);
    private final DefaultTableModel classTradeModel = readOnlyModel(CLASS_TRADE_COLUMNS);
    private final JTable classTradeTable = new JTable(classTradeModel);
    private final DefaultTableModel holdingTradeModel = readOnlyModel(HOLDING_TRADE_COLUMNS);
    private final JTable holdingTradeTable = new JTable(holdingTradeModel);
    private final JPanel holdingTradeSection = new JPanel(new BorderLayout(0, 6));
    private final JLabel unheldNote = new JLabel();
    private final JLabel noTradesLabel = new JLabel(" ");
    private final CardLayout tradeCards = new CardLayout();
    private final JPanel tradeArea = new JPanel(tradeCards);

    private final JLabel emptyLabel = new JLabel(NO_RESULTS, SwingConstants.CENTER);
    private final CardLayout resultCards = new CardLayout();
    private final JPanel resultArea = new JPanel(resultCards);

    /** The drift rows on screen, so the renderer can colour each status. */
    private List<DriftTableRow> shownDriftRows = new ArrayList<>();

    /**
     * Creates the rebalancing screen.
     *
     * @param controller        starts the rebalancing planner use case
     * @param viewModel         holds what this screen displays
     * @param loggedInViewModel says who is logged in
     */
    public RebalanceView(RebalanceController controller, RebalanceViewModel viewModel,
                         LoggedInViewModel loggedInViewModel) {
        super(new BorderLayout());
        this.controller = controller;
        this.viewModel = viewModel;
        this.loggedInViewModel = loggedInViewModel;
        marketTask = new SessionTask(loggedInViewModel);

        for (int i = 0; i < targetFields.length; i++) {
            targetFields[i] = new JTextField(5);
        }
        setBackground(AppStyle.PAGE);
        setBorder(BorderFactory.createEmptyBorder(20, 24, 24, 24));
        nameComponents();

        JPanel top = new JPanel(new GridBagLayout());
        top.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(0, 0, 16, 0);
        top.add(buildHeader(), c);
        top.add(buildForm(), c);
        add(top, BorderLayout.NORTH);

        emptyLabel.setFont(AppStyle.BASE);
        emptyLabel.setForeground(AppStyle.MUTED);
        CardPanel emptyCard = new CardPanel(new BorderLayout());
        emptyCard.add(emptyLabel, BorderLayout.CENTER);
        resultArea.setOpaque(false);
        resultArea.add(scrollable(buildResults()), RESULTS_CARD);
        resultArea.add(emptyCard, EMPTY_CARD);
        add(resultArea, BorderLayout.CENTER);

        planButton.addActionListener(e -> plan());
        resetButton.addActionListener(e -> resetForm());
        DocumentListener totalUpdater = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                updateTotal();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                updateTotal();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                updateTotal();
            }
        };
        for (JTextField field : targetFields) {
            field.getDocument().addDocumentListener(totalUpdater);
        }
        viewModel.addPropertyChangeListener(e -> marketTask.publishForOwner(() -> show((RebalanceState) e.getNewValue())));
        loggedInViewModel.addPropertyChangeListener(
                e -> onEdt(() -> sessionChanged((LoggedInState) e.getNewValue())));

        resetForm();
        sessionChanged(loggedInViewModel.getState());
    }

    /** Keeps provider and repository requests off Swing's event thread in the integrated app. */
    public void enableBackgroundMarketData() {
        marketTask.enableBackground();
    }

    public String getViewName() {
        return viewModel.getViewName();
    }

    // ---- actions ----

    /** Reads the form and asks the controller for a plan. */
    private void plan() {
        if (marketTask.isRunning()) {
            return;
        }
        String username = loggedInViewModel.getState().getUsername();
        if (username.isEmpty()) {
            showError("Please log in to plan a rebalance.");
            return;
        }
        Map<String, Double> targets = new LinkedHashMap<>();
        for (int i = 0; i < targetFields.length; i++) {
            String text = cleanNumber(targetFields[i].getText());
            if (text.isEmpty()) {
                continue;
            }
            Double percent = parse(text);
            if (percent == null) {
                showError("The target for " + CLASS_LABELS[i] + " must be a number, like 60 or 12.5.");
                return;
            }
            targets.put(CLASS_NAMES[i], percent);
        }
        Double threshold = parse(cleanNumber(thresholdField.getText()));
        if (threshold == null) {
            showError("The drift threshold must be a number, like 5.");
            return;
        }
        marketTask.run(() -> controller.execute(username, targets, threshold), busy -> {
            planButton.setEnabled(!busy);
            planButton.setText(busy ? "Planning..." : "Plan rebalance");
        }, () -> showError("Unable to complete the rebalancing plan."));
    }

    /** Clears old results when someone logs in or out. */
    private void sessionChanged(LoggedInState session) {
        resetForm();
        hideBanner();
        if (session.isLoggedIn()) {
            userLabel.setText("Signed in as " + session.getUsername());
            emptyLabel.setText(NO_RESULTS);
        } else {
            userLabel.setText("Not signed in");
            emptyLabel.setText(LOGGED_OUT);
        }
        resultCards.show(resultArea, EMPTY_CARD);
    }

    /** Shows the running total of the targets, so the user can see when they reach 100%. */
    private void updateTotal() {
        double sum = 0;
        for (JTextField field : targetFields) {
            String text = cleanNumber(field.getText());
            if (text.isEmpty()) {
                continue;
            }
            Double value = parse(text);
            if (value == null) {
                totalLabel.setText("Total: check your numbers");
                totalLabel.setForeground(AppStyle.ERROR_TEXT);
                return;
            }
            sum += value;
        }
        boolean complete = Math.abs(sum - 100) <= 0.01;
        totalLabel.setText(complete
                ? String.format(Locale.CANADA, "Total: %s%% (ready)", formatNumber(sum))
                : String.format(Locale.CANADA, "Total: %s%% (must be 100%%)", formatNumber(sum)));
        totalLabel.setForeground(complete ? AppStyle.SUCCESS_TEXT : AppStyle.ERROR_TEXT);
    }

    // ---- displaying the state ----

    /** Displays the state the presenter put in the ViewModel. */
    private void show(RebalanceState state) {
        if (!state.getError().isEmpty()) {
            // Keep any earlier results on screen; just explain what went wrong.
            showError(state.getError());
            return;
        }
        hideBanner();

        totalValueLabel.setText(state.getTotalValue());
        thresholdLabel.setText("±" + state.getDriftThreshold());
        int toAdjust = state.getAssetClassTrades().size();
        classesToAdjustLabel.setText(String.valueOf(toAdjust));
        classesToAdjustNote.setText("of " + state.getDriftTable().size() + " asset classes");

        boolean needed = state.isRebalancingNeeded();
        verdictBadge.setText(needed ? "Rebalancing needed" : "On target");
        verdictBadge.setForeground(needed ? AppStyle.WARNING_TEXT : AppStyle.SUCCESS_TEXT);
        verdictBadge.setBackground(needed ? AppStyle.WARNING_BACKGROUND : AppStyle.SUCCESS_BACKGROUND);
        verdictText.setText(state.getMessage());
        warningLabel.setText(state.getWarning());
        warningLabel.setVisible(!state.getWarning().isEmpty());

        shownDriftRows = new ArrayList<>(state.getDriftTable());
        driftModel.setRowCount(0);
        for (DriftTableRow row : shownDriftRows) {
            driftModel.addRow(new Object[] {row.getAssetClass(), row.getCurrent(), row.getTarget(),
                    row.getDrift(), row.getStatus()});
        }

        classTradeModel.setRowCount(0);
        Set<String> classesWithoutHoldings = new LinkedHashSet<>();
        for (TradeTableRow row : state.getAssetClassTrades()) {
            classTradeModel.addRow(new Object[] {row.getSide(), row.getAssetClass(), row.getAmount()});
            classesWithoutHoldings.add(row.getAssetClass());
        }
        holdingTradeModel.setRowCount(0);
        for (TradeTableRow row : state.getHoldingTrades()) {
            holdingTradeModel.addRow(new Object[] {row.getSide(), row.getTicker(), row.getAssetClass(),
                    row.getShares(), row.getAmount()});
            classesWithoutHoldings.remove(row.getAssetClass());
        }
        holdingTradeSection.setVisible(!state.getHoldingTrades().isEmpty());
        unheldNote.setText("You have no " + String.join(" or ", classesWithoutHoldings)
                + " holdings yet, so there is no security to split that trade across."
                + " Use Stock Lookup to choose one.");
        unheldNote.setVisible(!classesWithoutHoldings.isEmpty());

        noTradesLabel.setText("No trades needed. Every asset class is within " + state.getDriftThreshold()
                + " of its target.");
        tradeCards.show(tradeArea, needed ? TRADES_CARD : NO_TRADES_CARD);
        resultCards.show(resultArea, RESULTS_CARD);
        revalidate();
        repaint();
    }

    private void showError(String message) {
        messageLabel.setText(message);
        messageLabel.setForeground(AppStyle.ERROR_TEXT);
        messageLabel.setBackground(AppStyle.ERROR_BACKGROUND);
        messageLabel.setVisible(true);
    }

    private void hideBanner() {
        messageLabel.setText(" ");
        messageLabel.setVisible(false);
    }

    private void resetForm() {
        for (int i = 0; i < targetFields.length; i++) {
            targetFields[i].setText(formatNumber(DEFAULT_TARGETS[i]));
        }
        thresholdField.setText(formatNumber(RebalanceController.DEFAULT_DRIFT_THRESHOLD_PERCENT));
        updateTotal();
    }

    // ---- building the layout ----

    private JPanel buildHeader() {
        JLabel title = new JLabel("Rebalance");
        title.setFont(AppStyle.TITLE);
        title.setForeground(AppStyle.TEXT);
        JLabel subtitle = new JLabel("Plan the trades that bring your portfolio back to your target mix");
        subtitle.setFont(AppStyle.BASE);
        subtitle.setForeground(AppStyle.MUTED);
        userLabel.setFont(AppStyle.BASE);
        userLabel.setForeground(AppStyle.MUTED);

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        JPanel titles = new JPanel(new GridLayout(2, 1, 0, 2));
        titles.setOpaque(false);
        titles.add(title);
        titles.add(subtitle);
        header.add(titles, BorderLayout.WEST);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        right.setOpaque(false);
        right.add(userLabel);
        header.add(right, BorderLayout.EAST);
        return header;
    }

    private JPanel buildForm() {
        CardPanel card = new CardPanel(new BorderLayout(0, 12));
        JPanel titleRow = new JPanel(new BorderLayout());
        titleRow.setOpaque(false);
        JLabel title = new JLabel("Target allocation");
        title.setFont(AppStyle.CARD_TITLE);
        title.setForeground(AppStyle.TEXT);
        titleRow.add(title, BorderLayout.WEST);
        totalLabel.setFont(AppStyle.SMALL_BOLD);
        titleRow.add(totalLabel, BorderLayout.EAST);
        card.add(titleRow, BorderLayout.NORTH);

        JPanel fields = new JPanel(new GridBagLayout());
        fields.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.anchor = GridBagConstraints.LAST_LINE_START;
        c.fill = GridBagConstraints.HORIZONTAL;
        for (int i = 0; i < targetFields.length; i++) {
            JLabel label = addLabelledField(fields, c, i, CLASS_LABELS[i] + " (%)", targetFields[i], 1.0);
            label.setIcon(new SwatchIcon(AppStyle.colourFor(CLASS_NAMES[i])));
            label.setIconTextGap(6);
        }
        addLabelledField(fields, c, targetFields.length, "Drift threshold (%)", thresholdField, 1.0);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        buttons.setOpaque(false);
        buttons.add(planButton);
        buttons.add(Box.createHorizontalStrut(8));
        buttons.add(resetButton);
        c.gridx = targetFields.length + 1;
        c.gridy = 1;
        c.weightx = 0;
        c.insets = new Insets(0, 0, 0, 0);
        fields.add(buttons, c);
        card.add(fields, BorderLayout.CENTER);

        messageLabel.setFont(AppStyle.BASE);
        messageLabel.setOpaque(true);
        messageLabel.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        messageLabel.setVisible(false);
        card.add(messageLabel, BorderLayout.SOUTH);
        return card;
    }

    private JPanel buildResults() {
        // Three summary cards in a row.
        JPanel stats = new JPanel(new GridLayout(1, 3, 16, 0));
        stats.setOpaque(false);
        stats.add(statCard("PORTFOLIO VALUE", totalValueLabel, new JLabel("At current prices")));
        stats.add(statCard("DRIFT THRESHOLD", thresholdLabel, new JLabel("Allowed distance from target")));
        stats.add(statCard("CLASSES TO ADJUST", classesToAdjustLabel, classesToAdjustNote));

        // Verdict badge, the headline message and any stale-price warning.
        CardPanel verdict = new CardPanel(new BorderLayout(0, 10));
        JPanel badgeRow = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        badgeRow.setOpaque(false);
        verdictBadge.setFont(AppStyle.SMALL_BOLD);
        verdictBadge.setOpaque(true);
        verdictBadge.setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));
        badgeRow.add(verdictBadge);
        verdict.add(badgeRow, BorderLayout.NORTH);
        verdictText.setFont(AppStyle.BASE);
        verdictText.setForeground(AppStyle.TEXT);
        verdictText.setEditable(false);
        verdictText.setFocusable(false);
        verdictText.setOpaque(false);
        verdictText.setLineWrap(true);
        verdictText.setWrapStyleWord(true);
        verdictText.setBorder(null);
        verdict.add(verdictText, BorderLayout.CENTER);
        warningLabel.setFont(AppStyle.BASE);
        warningLabel.setOpaque(true);
        warningLabel.setForeground(AppStyle.WARNING_TEXT);
        warningLabel.setBackground(AppStyle.WARNING_BACKGROUND);
        warningLabel.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        warningLabel.setVisible(false);
        verdict.add(warningLabel, BorderLayout.SOUTH);

        // Current vs target for every asset class.
        CardPanel driftCard = new CardPanel(new BorderLayout(0, 12));
        driftCard.add(cardTitle("Current vs. target", driftTable), BorderLayout.NORTH);
        styleTable(driftTable, 1, 3, new DriftCellRenderer());
        driftCard.add(tableBlock(driftTable), BorderLayout.CENTER);

        // The suggested trades, by asset class and by holding.
        CardPanel tradesCard = new CardPanel(new BorderLayout(0, 12));
        JPanel tradesHeader = new JPanel(new GridLayout(2, 1, 0, 2));
        tradesHeader.setOpaque(false);
        tradesHeader.add(cardTitle("Suggested trades", classTradeTable));
        JLabel tradesNote = new JLabel("This is a plan only. No trades are placed for you.");
        tradesNote.setFont(AppStyle.SMALL);
        tradesNote.setForeground(AppStyle.MUTED);
        tradesHeader.add(tradesNote);
        tradesCard.add(tradesHeader, BorderLayout.NORTH);

        TradeCellRenderer tradeRenderer = new TradeCellRenderer();
        styleTable(classTradeTable, 2, 2, tradeRenderer);
        styleTable(holdingTradeTable, 3, 4, tradeRenderer);
        JPanel classSection = new JPanel(new BorderLayout(0, 6));
        classSection.setOpaque(false);
        classSection.add(AppStyle.caption("BY ASSET CLASS"), BorderLayout.NORTH);
        classSection.add(tableBlock(classTradeTable), BorderLayout.CENTER);
        holdingTradeSection.setOpaque(false);
        holdingTradeSection.add(AppStyle.caption("BY HOLDING"), BorderLayout.NORTH);
        holdingTradeSection.add(tableBlock(holdingTradeTable), BorderLayout.CENTER);
        unheldNote.setFont(AppStyle.SMALL);
        unheldNote.setForeground(AppStyle.MUTED);

        JPanel tradeTables = new JPanel(new GridBagLayout());
        tradeTables.setOpaque(false);
        GridBagConstraints t = new GridBagConstraints();
        t.gridx = 0;
        t.weightx = 1;
        t.fill = GridBagConstraints.HORIZONTAL;
        t.insets = new Insets(0, 0, 14, 0);
        tradeTables.add(classSection, t);
        tradeTables.add(holdingTradeSection, t);
        t.insets = new Insets(0, 0, 0, 0);
        tradeTables.add(unheldNote, t);

        noTradesLabel.setFont(AppStyle.BASE);
        noTradesLabel.setForeground(AppStyle.MUTED);
        tradeArea.setOpaque(false);
        tradeArea.add(tradeTables, TRADES_CARD);
        tradeArea.add(noTradesLabel, NO_TRADES_CARD);
        tradesCard.add(tradeArea, BorderLayout.CENTER);

        JPanel results = new WidthTrackingPanel();
        results.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(0, 0, 16, 0);
        results.add(stats, c);
        results.add(verdict, c);
        results.add(driftCard, c);
        c.insets = new Insets(0, 0, 0, 0);
        results.add(tradesCard, c);
        // Pushes the cards to the top when the window is taller than they are.
        c.weighty = 1;
        results.add(filler(), c);
        return results;
    }

    private static JComponent filler() {
        JPanel filler = new JPanel();
        filler.setOpaque(false);
        return filler;
    }

    private static JScrollPane scrollable(JPanel content) {
        JScrollPane scroll = new JScrollPane(content,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        return scroll;
    }

    private static CardPanel statCard(String caption, JLabel value, JLabel note) {
        CardPanel card = new CardPanel(new GridLayout(3, 1, 0, 4));
        card.add(AppStyle.caption(caption));
        value.setFont(AppStyle.BIG_NUMBER);
        value.setForeground(AppStyle.TEXT);
        card.add(value);
        note.setFont(AppStyle.SMALL);
        note.setForeground(AppStyle.MUTED);
        card.add(note);
        return card;
    }

    private static JLabel cardTitle(String text, JComponent describes) {
        JLabel title = new JLabel(text);
        title.setFont(AppStyle.CARD_TITLE);
        title.setForeground(AppStyle.TEXT);
        title.setLabelFor(describes);
        return title;
    }

    /** A table with its header above it, sized to fit every row (the page scrolls, not the table). */
    private static JPanel tableBlock(JTable table) {
        JPanel block = new JPanel(new BorderLayout());
        block.setBorder(BorderFactory.createLineBorder(AppStyle.CARD_BORDER));
        block.setBackground(Color.WHITE);
        block.add(table.getTableHeader(), BorderLayout.NORTH);
        block.add(table, BorderLayout.CENTER);
        return block;
    }

    /**
     * Gives a table the same look as the dashboard's holdings table.
     *
     * @param firstRight the first column to right-align (numbers)
     * @param lastRight  the last column to right-align
     */
    private static void styleTable(JTable table, int firstRight, int lastRight,
                                   DefaultTableCellRenderer renderer) {
        table.setFont(AppStyle.BASE);
        table.setRowHeight(ROW_HEIGHT);
        table.setShowVerticalLines(false);
        table.setGridColor(AppStyle.CARD_BORDER);
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setFocusable(false);
        table.setRowSelectionAllowed(false);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getTableHeader().setReorderingAllowed(false);
        table.getTableHeader().setResizingAllowed(false);
        table.setDefaultRenderer(Object.class, renderer);

        DefaultTableCellRenderer headerRenderer = new DefaultTableCellRenderer();
        JTableHeader header = table.getTableHeader();
        header.setDefaultRenderer((t, value, selected, focused, row, column) -> {
            JLabel label = (JLabel) headerRenderer.getTableCellRendererComponent(
                    t, value, false, false, row, column);
            label.setFont(AppStyle.SMALL_BOLD);
            label.setForeground(AppStyle.MUTED);
            label.setBackground(AppStyle.TABLE_HEADER);
            label.setOpaque(true);
            label.setHorizontalAlignment(column >= firstRight && column <= lastRight
                    ? SwingConstants.RIGHT : SwingConstants.LEFT);
            label.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
            return label;
        });
        header.setPreferredSize(new Dimension(header.getPreferredSize().width, 32));
        table.putClientProperty("firstRight", firstRight);
        table.putClientProperty("lastRight", lastRight);
    }

    private static JLabel addLabelledField(JPanel panel, GridBagConstraints c, int column,
                                           String text, JComponent field, double weight) {
        JLabel label = AppStyle.caption(text);
        label.setLabelFor(field);
        AppStyle.styleField(field);
        c.gridx = column;
        c.weightx = weight;
        c.gridy = 0;
        c.insets = new Insets(0, 0, 4, 12);
        panel.add(label, c);
        c.gridy = 1;
        c.insets = new Insets(0, 0, 0, 12);
        panel.add(field, c);
        return label;
    }

    private static DefaultTableModel readOnlyModel(String[] columns) {
        return new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
    }

    /** Names let tests (and screen readers) find each component. */
    private void nameComponents() {
        userLabel.setName("rebalanceUser");
        for (int i = 0; i < targetFields.length; i++) {
            targetFields[i].setName("rebalanceTarget" + CLASS_NAMES[i]);
        }
        thresholdField.setName("rebalanceThreshold");
        totalLabel.setName("rebalanceTargetTotal");
        planButton.setName("rebalancePlanButton");
        resetButton.setName("rebalanceResetButton");
        messageLabel.setName("rebalanceMessage");
        totalValueLabel.setName("rebalanceTotalValue");
        thresholdLabel.setName("rebalanceThresholdValue");
        classesToAdjustLabel.setName("rebalanceClassesToAdjust");
        verdictBadge.setName("rebalanceVerdict");
        verdictText.setName("rebalanceSummary");
        warningLabel.setName("rebalanceWarning");
        driftTable.setName("rebalanceDriftTable");
        classTradeTable.setName("rebalanceClassTradeTable");
        holdingTradeTable.setName("rebalanceHoldingTradeTable");
        unheldNote.setName("rebalanceUnheldNote");
        noTradesLabel.setName("rebalanceNoTrades");
        emptyLabel.setName("rebalanceEmpty");
    }

    // ---- small helpers ----

    /** Removes spaces and a trailing percent sign, so "60 %" and "60%" both work. */
    private static String cleanNumber(String text) {
        String cleaned = text.trim();
        if (cleaned.endsWith("%")) {
            cleaned = cleaned.substring(0, cleaned.length() - 1).trim();
        }
        return cleaned;
    }

    /** Returns the number in the text, or null if it is not a finite number. */
    private static Double parse(String text) {
        try {
            double value = Double.parseDouble(text);
            return Double.isFinite(value) ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Shows whole numbers without decimals ("60") and others with up to two ("12.5"). */
    private static String formatNumber(double value) {
        if (Math.abs(value - Math.rint(value)) < 1e-9) {
            return String.valueOf((long) Math.rint(value));
        }
        return String.format(Locale.ROOT, "%.2f", value).replaceAll("0+$", "");
    }

    private static void onEdt(Runnable update) {
        if (SwingUtilities.isEventDispatchThread()) {
            update.run();
        } else {
            SwingUtilities.invokeLater(update);
        }
    }

    // ---- renderers and small components ----

    /** Striped rows, numbers right-aligned, and a colour swatch beside each asset class. */
    private static class StripedCellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                       boolean focused, int row, int column) {
            JLabel cell = (JLabel) super.getTableCellRendererComponent(
                    table, value, false, false, row, column);
            int firstRight = (Integer) table.getClientProperty("firstRight");
            int lastRight = (Integer) table.getClientProperty("lastRight");
            cell.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
            cell.setFont(AppStyle.BASE);
            cell.setForeground(AppStyle.TEXT);
            cell.setHorizontalAlignment(column >= firstRight && column <= lastRight
                    ? SwingConstants.RIGHT : SwingConstants.LEFT);
            String header = table.getColumnName(column);
            cell.setIcon("Asset class".equals(header)
                    ? new SwatchIcon(AppStyle.colourFor(String.valueOf(value))) : null);
            cell.setIconTextGap(8);
            cell.setBackground(row % 2 == 0 ? Color.WHITE : AppStyle.TABLE_STRIPE);
            return cell;
        }
    }

    /** Writes each drift status in colour as well as words. */
    private final class DriftCellRenderer extends StripedCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                       boolean focused, int row, int column) {
            JLabel cell = (JLabel) super.getTableCellRendererComponent(
                    table, value, selected, focused, row, column);
            if (column == 0) {
                cell.setFont(AppStyle.BASE.deriveFont(Font.BOLD));
            }
            if (column == 4 && row < shownDriftRows.size()) {
                cell.setFont(AppStyle.SMALL_BOLD);
                cell.setForeground(shownDriftRows.get(row).isOutsideThreshold()
                        ? AppStyle.WARNING_TEXT : AppStyle.SUCCESS_TEXT);
            }
            return cell;
        }
    }

    /** Shows BUY and SELL in bold, in different colours. */
    private static final class TradeCellRenderer extends StripedCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                       boolean focused, int row, int column) {
            JLabel cell = (JLabel) super.getTableCellRendererComponent(
                    table, value, selected, focused, row, column);
            if (column == 0) {
                cell.setFont(AppStyle.SMALL_BOLD);
                cell.setForeground("BUY".equals(value) ? AppStyle.SUCCESS_TEXT : AppStyle.ERROR_TEXT);
            } else if ("Ticker".equals(table.getColumnName(column))) {
                cell.setFont(AppStyle.BASE.deriveFont(Font.BOLD));
            }
            return cell;
        }
    }

    /** A small rounded colour square that marks an asset class. */
    private static final class SwatchIcon implements Icon {
        private static final int SIZE = 10;
        private final Color colour;

        SwatchIcon(Color colour) {
            this.colour = colour;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(colour);
            g2.fillRoundRect(x, y, SIZE, SIZE, 4, 4);
            g2.dispose();
        }

        @Override
        public int getIconWidth() {
            return SIZE;
        }

        @Override
        public int getIconHeight() {
            return SIZE;
        }
    }

    /** A panel that fills the scroll pane's width, so only vertical scrolling is ever needed. */
    private static final class WidthTrackingPanel extends JPanel implements Scrollable {
        WidthTrackingPanel() {
            super(new GridBagLayout());
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return Math.max(visible.height - 32, 16);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return getParent() != null && getParent().getHeight() > getPreferredSize().height;
        }
    }
}
