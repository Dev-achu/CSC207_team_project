package view;

import interface_adapter.account.LoggedInState;
import interface_adapter.account.LoggedInViewModel;
import interface_adapter.dashboard.AddTransactionController;
import interface_adapter.dashboard.DashboardState;
import interface_adapter.dashboard.DashboardViewModel;
import interface_adapter.stock_lookup.StockLookupController;
import interface_adapter.stock_lookup.StockLookupState;
import interface_adapter.stock_lookup.StockLookupViewModel;
import view.common.AppStyle;
import view.common.CardPanel;
import view.common.StyledButton;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.concurrent.ExecutionException;

/** Displays stock lookup results and lets signed-in users record a buy in their portfolio. */
public final class StockLookupView extends JPanel {
    private final StockLookupController lookupController;
    private final AddTransactionController transactionController;
    private final LoggedInViewModel session;
    private final Runnable onPurchaseRecorded;
    private final JLabel userLabel = new JLabel(" ");
    private final JTextField ticker = new JTextField(12);
    private final TickerSuggestions suggestions = new TickerSuggestions(ticker, this::lookUp);
    private final JButton search = new StyledButton("Look up", true);
    private final JButton add = new StyledButton("Add to portfolio", false);
    private final JLabel security = new JLabel();
    private final JLabel quote = new JLabel();
    private final JLabel metrics = new JLabel();
    private final JLabel lookupStatus = new JLabel();
    private final JLabel portfolioStatus = new JLabel(" ");
    private final JTextArea holdings = new JTextArea(4, 40);
    private final StockPriceChart chart = new StockPriceChart();
    private final JPanel purchaseForm = new JPanel(new GridLayout(0, 2, 8, 6));
    private final JTextField quantityField = new JTextField();
    private final JTextField priceField = new JTextField();
    private final JTextField dateField = new JTextField();

    private StockLookupState currentResult;
    private LoggedInState purchaseSession;
    private boolean busy;

    /** Builds the screen and listens for lookup, portfolio, and login updates. */
    public StockLookupView(StockLookupController lookupController, StockLookupViewModel lookupModel,
                           AddTransactionController transactionController, DashboardViewModel dashboardModel,
                           LoggedInViewModel session) {
        this(lookupController, lookupModel, transactionController, dashboardModel, session, () -> { });
    }

    /** Builds the screen and runs a callback whenever a purchase is recorded. */
    public StockLookupView(StockLookupController lookupController, StockLookupViewModel lookupModel,
                           AddTransactionController transactionController, DashboardViewModel dashboardModel,
                           LoggedInViewModel session, Runnable onPurchaseRecorded) {
        super(new BorderLayout(0, 14));
        this.lookupController = lookupController;
        this.transactionController = transactionController;
        this.session = session;
        this.onPurchaseRecorded = onPurchaseRecorded == null ? () -> { } : onPurchaseRecorded;
        setBackground(AppStyle.PAGE);
        setBorder(BorderFactory.createEmptyBorder(20, 24, 24, 24));
        nameComponents();
        add(buildTopPanel(), BorderLayout.NORTH);
        add(buildChartCard(), BorderLayout.CENTER);
        add(buildPortfolioPanel(), BorderLayout.SOUTH);

        search.addActionListener(event -> lookUp());
        ticker.addActionListener(event -> {
            if (!suggestions.acceptSelection()) {
                lookUp();
            }
        });
        add.addActionListener(event -> addToPortfolio());
        lookupModel.addPropertyChangeListener(event -> {
            StockLookupState state = (StockLookupState) event.getNewValue();
            SwingUtilities.invokeLater(() -> showLookup(state));
        });
        dashboardModel.addPropertyChangeListener(event -> {
            DashboardState state = (DashboardState) event.getNewValue();
            LoggedInState owner = purchaseSession;
            SwingUtilities.invokeLater(() -> {
                // A background purchase can finish after its owner has signed out.
                if (owner == session.getState()) {
                    showPortfolio(state);
                    if (state.getError().isEmpty()) {
                        this.onPurchaseRecorded.run();
                    }
                }
            });
        });
        session.addPropertyChangeListener(event -> SwingUtilities.invokeLater(() -> {
            updateUserLabel(session.getState());
            purchaseForm.setVisible(false);
            holdings.setText("");
            portfolioStatus.setText(" ");
            updateButtons();
        }));
        updateUserLabel(session.getState());
        showLookup(lookupModel.getState());
    }

    private JPanel buildTopPanel() {
        JPanel top = new JPanel(new BorderLayout(0, 12));
        top.setOpaque(false);
        top.add(buildHeader(), BorderLayout.NORTH);
        top.add(buildSearchPanel(), BorderLayout.CENTER);
        return top;
    }

    private JPanel buildHeader() {
        JLabel title = new JLabel("Stock Lookup");
        title.setFont(AppStyle.TITLE);
        title.setForeground(AppStyle.TEXT);
        JLabel subtitle = new JLabel("Search a ticker to inspect its quote, price history and key metrics");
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

    private JPanel buildSearchPanel() {
        CardPanel panel = new CardPanel(new GridLayout(0, 1, 0, 6));
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 0));
        controls.setOpaque(false);
        JLabel tickerLabel = AppStyle.caption("TICKER");
        tickerLabel.setLabelFor(ticker);
        AppStyle.styleField(ticker);
        controls.add(tickerLabel);
        controls.add(ticker);
        controls.add(search);
        security.setFont(AppStyle.CARD_TITLE);
        security.setForeground(AppStyle.TEXT);
        quote.setFont(AppStyle.CARD_TITLE);
        quote.setForeground(AppStyle.TEXT);
        metrics.setFont(AppStyle.SMALL);
        metrics.setForeground(AppStyle.MUTED);
        lookupStatus.setFont(AppStyle.SMALL);
        lookupStatus.setForeground(AppStyle.MUTED);
        panel.add(controls);
        panel.add(security);
        panel.add(quote);
        panel.add(metrics);
        panel.add(lookupStatus);
        return panel;
    }

    private JPanel buildChartCard() {
        CardPanel card = new CardPanel(new BorderLayout(0, 8));
        JLabel chartTitle = new JLabel("Price history");
        chartTitle.setFont(AppStyle.CARD_TITLE);
        chartTitle.setForeground(AppStyle.TEXT);
        card.add(chartTitle, BorderLayout.NORTH);
        card.add(chart, BorderLayout.CENTER);
        return card;
    }

    /** Builds the purchase controls, inline trade form, and holdings summary. */
    private JPanel buildPortfolioPanel() {
        CardPanel panel = new CardPanel(new BorderLayout(0, 8));
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 0));
        controls.setOpaque(false);
        portfolioStatus.setFont(AppStyle.BASE);
        portfolioStatus.setForeground(AppStyle.TEXT);
        controls.add(add);
        controls.add(portfolioStatus);
        purchaseForm.setOpaque(false);
        purchaseForm.setVisible(false);
        addFormField(purchaseForm, "Shares", quantityField);
        addFormField(purchaseForm, "Price per share", priceField);
        addFormField(purchaseForm, "Trade date (YYYY-MM-DD)", dateField);
        JButton record = new StyledButton("Record purchase", true);
        record.setName("lookupRecordPurchase");
        record.addActionListener(event -> recordPurchase());
        JButton cancel = new StyledButton("Cancel", false);
        cancel.addActionListener(event -> {
            purchaseForm.setVisible(false);
            portfolioStatus.setText(" ");
            add.requestFocusInWindow();
        });
        purchaseForm.add(record);
        purchaseForm.add(cancel);
        JPanel purchaseControls = new JPanel(new BorderLayout(0, 8));
        purchaseControls.setOpaque(false);
        purchaseControls.add(controls, BorderLayout.NORTH);
        purchaseControls.add(purchaseForm, BorderLayout.CENTER);
        holdings.setEditable(false);
        holdings.setFont(AppStyle.BASE);
        holdings.setForeground(AppStyle.TEXT);
        holdings.setBackground(Color.WHITE);
        holdings.getAccessibleContext().setAccessibleName("Portfolio holdings");
        JScrollPane scroll = new JScrollPane(holdings);
        scroll.setBorder(BorderFactory.createLineBorder(AppStyle.CARD_BORDER));
        panel.add(purchaseControls, BorderLayout.NORTH);
        panel.add(scroll, BorderLayout.CENTER);
        return panel;
    }

    private void updateUserLabel(LoggedInState state) {
        userLabel.setText(state != null && state.isLoggedIn()
                ? "Signed in as " + state.getUsername() : "Not signed in");
    }

    private void nameComponents() {
        userLabel.setName("lookupUser");
        ticker.setName("lookupTicker");
        search.setName("lookupSearchButton");
        add.setName("lookupAddButton");
        security.setName("lookupSecurity");
        quote.setName("lookupQuote");
        metrics.setName("lookupMetrics");
        lookupStatus.setName("lookupStatus");
        portfolioStatus.setName("lookupPortfolioStatus");
        holdings.setName("lookupHoldings");
        chart.setName("lookupChart");
        quantityField.setName("lookupPurchaseShares");
        priceField.setName("lookupPurchasePrice");
        dateField.setName("lookupPurchaseDate");
    }

    /** Captures the entered ticker and starts the lookup in the background. */
    private void lookUp() {
        if (busy) {
            return;
        }
        String submittedTicker = ticker.getText();
        suggestions.hide();
        if (purchaseForm.isVisible()) {
            purchaseForm.setVisible(false);
            portfolioStatus.setText(" ");
        }
        runTask(() -> lookupController.execute(submittedTicker), lookupStatus, "Loading market data...");
    }

    /** Displays the quote, metrics, chart, and warning from the lookup state. */
    private void showLookup(StockLookupState state) {
        currentResult = state;
        if (state.hasResult()) {
            String heading = state.getTicker().equals(state.getName())
                    ? state.getTicker() : state.getTicker() + " - " + state.getName();
            security.setText(heading);
            quote.setText("Latest close: " + state.getQuote() + " (" + state.getTradingDay() + ")");
            metrics.setText(state.getMetrics());
        } else {
            security.setText(" ");
            quote.setText(" ");
            metrics.setText(" ");
        }
        chart.setHistory(state.getCloses(), state.getFirstDate(), state.getLastDate());
        String status = state.getStatus();
        lookupStatus.setForeground(status.isEmpty() ? AppStyle.MUTED
                : state.hasResult() ? AppStyle.WARNING_TEXT : AppStyle.ERROR_TEXT);
        lookupStatus.setText(status.isEmpty() ? "Enter a ticker to look up its market data." : status);
        if (state.hasResult() && status.isEmpty()) {
            lookupStatus.setText(" ");
        }
        updateButtons();
    }

    /** Displays the holdings and feedback published by the dashboard. */
    private void showPortfolio(DashboardState state) {
        if (!state.getError().isEmpty()) {
            portfolioStatus.setForeground(AppStyle.ERROR_TEXT);
            portfolioStatus.setText(state.getError());
            return;
        }
        portfolioStatus.setForeground(AppStyle.SUCCESS_TEXT);
        portfolioStatus.setText("Purchase recorded. Portfolio value: " + state.getTotalValue());
        String rows = String.join(System.lineSeparator(), state.getHoldingRows());
        if (!state.getWarning().isEmpty()) {
            rows += System.lineSeparator() + state.getWarning();
        }
        holdings.setText(rows);
        holdings.setCaretPosition(0);
    }

    /** Opens the buy form for the current quote. */
    private void addToPortfolio() {
        if (busy || !session.getState().isLoggedIn() || !currentResult.hasResult()) {
            return;
        }
        purchaseSession = session.getState();
        quantityField.setText("1");
        priceField.setText(Double.toString(currentResult.getPrice()));
        dateField.setText(LocalDate.now().toString());
        portfolioStatus.setForeground(AppStyle.TEXT);
        portfolioStatus.setText("Record a " + currentResult.getTicker() + " buy");
        purchaseForm.setVisible(true);
        quantityField.requestFocusInWindow();
    }

    /** Validates the form and submits the buy for the account that opened it. */
    private void recordPurchase() {
        LoggedInState owner = purchaseSession;
        if (busy || !purchaseForm.isVisible() || owner != session.getState() || !owner.isLoggedIn()) {
            return;
        }
        double quantity = readPositiveNumber(quantityField);
        if (Double.isNaN(quantity)) {
            showPurchaseError(quantityField, "Enter a positive number of shares.");
            return;
        }
        double price = readPositiveNumber(priceField);
        if (Double.isNaN(price)) {
            showPurchaseError(priceField, "Enter a positive price per share.");
            return;
        }
        LocalDate date;
        try {
            date = LocalDate.parse(dateField.getText().strip());
        } catch (DateTimeParseException failure) {
            showPurchaseError(dateField, "Enter the trade date in YYYY-MM-DD format.");
            return;
        }
        String username = owner.getUsername();
        String selectedTicker = currentResult.getTicker();
        purchaseForm.setVisible(false);
        runTask(() -> transactionController.execute(username, selectedTicker, "BUY",
                quantity, price, date), portfolioStatus, "Recording purchase...");
    }

    /** Parses a positive, finite trade value and returns NaN for invalid input. */
    private double readPositiveNumber(JTextField field) {
        try {
            double value = Double.parseDouble(field.getText().strip());
            return Double.isFinite(value) && value > 0 ? value : Double.NaN;
        } catch (NumberFormatException failure) {
            return Double.NaN;
        }
    }

    /** Shows the validation message and focuses the field that needs correcting. */
    private void showPurchaseError(JTextField field, String message) {
        portfolioStatus.setForeground(AppStyle.ERROR_TEXT);
        portfolioStatus.setText(message);
        field.requestFocusInWindow();
    }

    /** Adds a styled trade field and associates it with its accessible label. */
    private void addFormField(JPanel form, String label, JTextField field) {
        JLabel fieldLabel = AppStyle.caption(label);
        fieldLabel.setLabelFor(field);
        AppStyle.styleField(field);
        form.add(fieldLabel);
        form.add(field);
    }

    /** Runs work off Swing's event thread and restores the controls afterward. */
    private void runTask(Runnable task, JLabel status, String loadingMessage) {
        LoggedInState owner = session.getState();
        busy = true;
        status.setForeground(AppStyle.MUTED);
        status.setText(loadingMessage);
        updateButtons();
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                task.run();
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                } catch (InterruptedException failure) {
                    Thread.currentThread().interrupt();
                    if (status != portfolioStatus || owner == session.getState()) {
                        status.setText("The operation was interrupted.");
                    }
                } catch (ExecutionException failure) {
                    if (status != portfolioStatus || owner == session.getState()) {
                        status.setText("The operation could not be completed.");
                    }
                } finally {
                    busy = false;
                    updateButtons();
                }
            }
        }.execute();
    }

    /** Enables search when idle and enables buying when a signed-in user has a result. */
    private void updateButtons() {
        if (busy) {
            suggestions.hide();
        }
        ticker.setEnabled(!busy);
        search.setEnabled(!busy);
        add.setEnabled(!busy && currentResult.hasResult() && session.getState().isLoggedIn());
    }
}
