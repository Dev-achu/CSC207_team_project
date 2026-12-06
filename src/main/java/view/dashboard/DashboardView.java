package view.dashboard;

import interface_adapter.account.LoggedInState;
import interface_adapter.account.LoggedInViewModel;
import interface_adapter.dashboard.AddTransactionController;
import interface_adapter.dashboard.DashboardState;
import interface_adapter.dashboard.DashboardViewModel;
import interface_adapter.dashboard.HoldingTableRow;
import interface_adapter.dashboard.LoadDashboardController;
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
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableRowSorter;
import view.TickerSuggestions;
import view.common.AppStyle;
import view.common.CardPanel;
import view.common.SessionTask;
import view.common.StyledButton;

/**
 * The Portfolio Dashboard screen (UC2).
 *
 * <p>Layout, top to bottom: a header with the user's name and a refresh button; two summary cards
 * (total value, and allocation as a coloured bar with text percentages); a form for adding a buy or
 * sell; and a table of holdings.
 *
 * <p>Like every View, it only reads input, calls a controller, and displays the state in its
 * ViewModel. It loads the dashboard automatically when a user logs in, by listening to the shared
 * {@link LoggedInViewModel}.
 *
 * <p>Accessibility: every field has a label, and allocation is always shown as text, never by
 * colour alone.
 */
public class DashboardView extends JPanel {
  private static final String[] COLUMNS = {
    "Ticker", "Asset class", "Shares", "Price", "Market value"
  };
  private static final String TABLE_CARD = "table";
  private static final String EMPTY_CARD = "empty";
  private static final String NO_HOLDINGS = "No holdings yet. Add your first transaction above.";
  private static final String LOGGED_OUT = "Log in to see your portfolio.";

  private final AddTransactionController addTransactionController;
  private final LoadDashboardController loadDashboardController;
  private final DashboardViewModel dashboardViewModel;
  private final LoggedInViewModel loggedInViewModel;
  private final SessionTask marketTask;

  private final JLabel userLabel = new JLabel(" ");
  private final JButton refreshButton = new StyledButton("Refresh prices", false);

  private final JLabel totalLabel = new JLabel("-");
  private final JLabel holdingsCountLabel = new JLabel(" ");
  private final AllocationBar allocationBar = new AllocationBar();
  private final JPanel allocationLegend = new JPanel(new FlowLayout(FlowLayout.LEADING, 14, 0));

  /** Asset types the user can pick: what is shown, and the name sent to the use case. */
  private static final String[] ASSET_TYPE_LABELS = {
    "Auto-detect", "Stock", "Bond", "Commodity", "Cash"
  };

  private static final String[] ASSET_TYPE_NAMES = {"", "STOCK", "BOND", "COMMODITY", "CASH"};
  private static final int CASH_INDEX = 4;
  private static final String[] TRADE_SIDES = {"BUY", "SELL"};
  private static final String[] CASH_SIDES = {"DEPOSIT", "WITHDRAW"};

  private final JComboBox<String> assetTypeBox = new JComboBox<>(ASSET_TYPE_LABELS);
  private final JTextField tickerField = new JTextField(7);
  private final JComboBox<String> typeBox = new JComboBox<>(TRADE_SIDES);
  private final JLabel typeCaption = AppStyle.caption("Buy or sell");
  private final JLabel quantityCaption = AppStyle.caption("Quantity");
  private final JLabel priceCaption = AppStyle.caption("Price per share");
  private final JTextField quantityField = new JTextField(6);
  private final TickerSuggestions tickerSuggestions =
      new TickerSuggestions(tickerField, () -> quantityField.requestFocusInWindow());
  private final JTextField priceField = new JTextField(7);
  private final JTextField dateField = new JTextField(9);
  private final JButton addButton = new StyledButton("Add transaction", true);
  private final JLabel messageLabel = new JLabel(" ");

  private final DefaultTableModel holdingsModel =
      new DefaultTableModel(COLUMNS, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
          return false;
        }
      };
  private final JTable holdingsTable = new JTable(holdingsModel);
  private final JLabel emptyHoldingsLabel = new JLabel(NO_HOLDINGS, SwingConstants.CENTER);
  private final CardLayout holdingsCards = new CardLayout();
  private final JPanel holdingsArea = new JPanel(holdingsCards);

  /** True between clicking "Add transaction" and the result arriving. */
  private boolean waitingForAdd;

  private boolean refreshQueued;

  /**
   * Creates the dashboard screen.
   *
   * @param addTransactionController starts the "add a transaction" use case
   * @param loadDashboardController starts the "load dashboard" use case
   * @param dashboardViewModel holds what this screen displays
   * @param loggedInViewModel says who is logged in
   */
  public DashboardView(
      AddTransactionController addTransactionController,
      LoadDashboardController loadDashboardController,
      DashboardViewModel dashboardViewModel,
      LoggedInViewModel loggedInViewModel) {
    super(new BorderLayout());
    this.addTransactionController = addTransactionController;
    this.loadDashboardController = loadDashboardController;
    this.dashboardViewModel = dashboardViewModel;
    this.loggedInViewModel = loggedInViewModel;
    marketTask = new SessionTask(loggedInViewModel);

    setBackground(AppStyle.PAGE);
    setBorder(BorderFactory.createEmptyBorder(20, 24, 24, 24));
    nameComponents();

    // Header, summary cards and form stacked at the top; holdings fill the rest.
    JPanel page = new JPanel(new GridBagLayout());
    page.setOpaque(false);
    GridBagConstraints c = new GridBagConstraints();
    c.gridx = 0;
    c.weightx = 1;
    c.fill = GridBagConstraints.HORIZONTAL;
    c.insets = new Insets(0, 0, 16, 0);
    page.add(buildHeader(), c);
    page.add(buildSummaryCards(), c);
    page.add(buildForm(), c);
    add(page, BorderLayout.NORTH);
    add(buildHoldings(), BorderLayout.CENTER);

    addButton.addActionListener(e -> submitTransaction());
    refreshButton.addActionListener(e -> loadDashboard());
    tickerField.addActionListener(
        e -> {
          if (!tickerSuggestions.acceptSelection()) {
            quantityField.requestFocusInWindow();
          }
        });
    quantityField.addActionListener(e -> priceField.requestFocusInWindow());
    priceField.addActionListener(e -> submitTransaction());
    dateField.addActionListener(e -> submitTransaction());

    dashboardViewModel.addPropertyChangeListener(
        e -> marketTask.publishForOwner(() -> show((DashboardState) e.getNewValue())));
    loggedInViewModel.addPropertyChangeListener(
        e -> onEdt(() -> sessionChanged((LoggedInState) e.getNewValue())));

    resetForm();
    if (loggedInViewModel.getState().isLoggedIn()) {
      userLabel.setText("Signed in as " + loggedInViewModel.getState().getUsername());
      loadDashboard();
    } else {
      showLoggedOut();
    }
  }

  /** Keeps provider and repository requests off Swing's event thread in the integrated app. */
  public void enableBackgroundMarketData() {
    marketTask.enableBackground();
  }

  /** Reloads the signed-in user's portfolio dashboard from the shared repository. */
  public void refresh() {
    onEdt(
        () -> {
          if (loggedInViewModel.getState().isLoggedIn()) {
            loadDashboard();
          }
        });
  }

  // ---- actions ----

  /** Reads the form and asks the controller to add the transaction. */
  private void submitTransaction() {
    if (marketTask.isRunning()) {
      return;
    }
    String username = loggedInViewModel.getState().getUsername();
    if (username.isEmpty()) {
      showError("Please log in to add transactions.");
      return;
    }
    double quantity;
    double price;
    LocalDate date;
    boolean cash = cashSelected();
    try {
      quantity = Double.parseDouble(quantityField.getText().trim());
    } catch (NumberFormatException e) {
      showError(
          cash
              ? "Amount must be a number, like 500 or 1250.50."
              : "Quantity must be a number, like 10 or 2.5.");
      return;
    }
    try {
      price = Double.parseDouble(priceField.getText().trim());
    } catch (NumberFormatException e) {
      showError("Price must be a number, like 150 or 99.95.");
      return;
    }
    try {
      date = LocalDate.parse(dateField.getText().trim());
    } catch (DateTimeParseException e) {
      showError("Date must look like 2026-11-29 (year-month-day).");
      return;
    }
    String ticker = tickerField.getText();
    int sideIndex = typeBox.getSelectedIndex();
    if (sideIndex < 0) {
      showError("Select a transaction type.");
      return;
    }
    // A deposit is recorded as buying cash and a withdrawal as selling it.
    String type = TRADE_SIDES[sideIndex];
    String assetType = ASSET_TYPE_NAMES[Math.max(assetTypeBox.getSelectedIndex(), 0)];
    waitingForAdd = true;
    runMarketTask(
        () ->
            addTransactionController.execute(
                username, ticker, type, quantity, price, date, assetType));
  }

  /** Asks the controller to show the logged-in user's current dashboard. */
  private void loadDashboard() {
    String username = loggedInViewModel.getState().getUsername();
    if (username.isEmpty()) {
      showLoggedOut();
      return;
    }
    if (marketTask.isRunning()) {
      refreshQueued = true;
      return;
    }
    runMarketTask(() -> loadDashboardController.execute(username));
  }

  /**
   * Serializes dashboard refreshes and writes, including refreshes requested on account switches.
   */
  private void runMarketTask(Runnable task) {
    marketTask.run(
        task,
        busy -> {
          addButton.setEnabled(!busy);
          refreshButton.setEnabled(!busy);
          if (busy) {
            showBanner("Loading portfolio data...", AppStyle.MUTED, AppStyle.CARD);
          } else if (refreshQueued) {
            refreshQueued = false;
            loadDashboard();
          }
        },
        () -> {
          waitingForAdd = false;
          showError("Unable to complete the portfolio operation.");
        });
  }

  /** Loads the new user's dashboard on log in; clears the screen on log out. */
  private void sessionChanged(LoggedInState session) {
    waitingForAdd = false;
    refreshQueued = false;
    dashboardViewModel.setState(new DashboardState());
    if (session.isLoggedIn()) {
      userLabel.setText("Signed in as " + session.getUsername());
      resetForm();
      loadDashboard();
    } else {
      showLoggedOut();
    }
  }

  // ---- displaying the state ----

  /** Displays the state the presenter put in the ViewModel. */
  private void show(DashboardState state) {
    if (!state.getError().isEmpty()) {
      showError(state.getError());
    } else if (!state.getWarning().isEmpty()) {
      showBanner(state.getWarning(), AppStyle.WARNING_TEXT, AppStyle.WARNING_BACKGROUND);
    } else {
      hideBanner();
    }

    totalLabel.setText(state.getTotalValue());
    int count = state.getHoldingTable().size();
    holdingsCountLabel.setText(count == 1 ? "1 holding" : count + " holdings");
    showAllocation(state.getAllocation(), state.getAllocationPercentages());
    showHoldings(state);

    // A successful add clears the form so the next trade starts fresh.
    if (waitingForAdd && state.getError().isEmpty()) {
      resetForm();
    }
    waitingForAdd = false;
  }

  private void showAllocation(Map<String, String> text, Map<String, Double> percentages) {
    allocationBar.setPercentages(percentages);
    allocationLegend.removeAll();
    if (text.isEmpty()) {
      allocationLegend.add(legendItem("No holdings yet", null));
    }
    for (Map.Entry<String, String> entry : text.entrySet()) {
      allocationLegend.add(
          legendItem(entry.getKey() + " " + entry.getValue(), AppStyle.colourFor(entry.getKey())));
    }
    allocationLegend.revalidate();
    allocationLegend.repaint();
  }

  private void showHoldings(DashboardState state) {
    holdingsModel.setRowCount(0);
    for (HoldingTableRow row : state.getHoldingTable()) {
      holdingsModel.addRow(
          new Object[] {
            row.getTicker(),
            row.getAssetClass(),
            row.getShares(),
            row.getPrice(),
            row.getMarketValue()
          });
    }
    if (state.getHoldingTable().isEmpty()) {
      emptyHoldingsLabel.setText(NO_HOLDINGS);
      holdingsCards.show(holdingsArea, EMPTY_CARD);
    } else {
      holdingsCards.show(holdingsArea, TABLE_CARD);
    }
  }

  private void showLoggedOut() {
    dashboardViewModel.setState(new DashboardState());
    userLabel.setText("Not signed in");
    totalLabel.setText("-");
    holdingsCountLabel.setText(" ");
    allocationBar.setPercentages(new LinkedHashMap<>());
    allocationLegend.removeAll();
    allocationLegend.add(legendItem("-", null));
    allocationLegend.revalidate();
    allocationLegend.repaint();
    holdingsModel.setRowCount(0);
    emptyHoldingsLabel.setText(LOGGED_OUT);
    holdingsCards.show(holdingsArea, EMPTY_CARD);
    hideBanner();
    resetForm();
  }

  private void showError(String message) {
    showBanner(message, AppStyle.ERROR_TEXT, AppStyle.ERROR_BACKGROUND);
  }

  private void showBanner(String message, Color text, Color background) {
    messageLabel.setText(message);
    messageLabel.setForeground(text);
    messageLabel.setBackground(background);
    messageLabel.setVisible(true);
  }

  private void hideBanner() {
    messageLabel.setText(" ");
    messageLabel.setVisible(false);
  }

  private void resetForm() {
    tickerSuggestions.hide();
    assetTypeBox.setSelectedIndex(0);
    applyAssetType();
    tickerField.setText("");
    typeBox.setSelectedIndex(0);
    quantityField.setText("");
    priceField.setText("");
    dateField.setText(LocalDate.now().toString());
  }

  /** Pre-fills the transaction form from the double-clicked holding row. */
  private void prefillFromSelectedHolding() {
    int viewRow = holdingsTable.getSelectedRow();
    if (viewRow < 0) {
      return;
    }
    int modelRow = holdingsTable.convertRowIndexToModel(viewRow);
    Object ticker = holdingsModel.getValueAt(modelRow, 0);
    Object price = holdingsModel.getValueAt(modelRow, 3);
    if (ticker != null) {
      tickerSuggestions.hide();
      tickerField.setText(String.valueOf(ticker));
    }
    if (price != null) {
      String cleanedPrice = String.valueOf(price).replaceAll("[^0-9.\\-]", "");
      if (!cleanedPrice.isEmpty()) {
        priceField.setText(cleanedPrice);
      }
    }
    quantityField.requestFocusInWindow();
  }

  private static double parseNumeric(Object value) {
    if (value == null) {
      return Double.NEGATIVE_INFINITY;
    }
    String cleaned = String.valueOf(value).replaceAll("[^0-9.\\-]", "");
    try {
      return Double.parseDouble(cleaned);
    } catch (NumberFormatException e) {
      return Double.NEGATIVE_INFINITY;
    }
  private boolean cashSelected() {
    return assetTypeBox.getSelectedIndex() == CASH_INDEX;
  }

  /**
   * Switches the form between trading a security and moving cash. Cash has no ticker and is always
   * worth $1, so the user only enters an amount to deposit or withdraw.
   */
  private void applyAssetType() {
    boolean cash = cashSelected();
    boolean wasCash = CASH_SIDES[0].equals(typeBox.getItemAt(0));
    if (cash == wasCash) {
      return;
    }
    int side = Math.max(typeBox.getSelectedIndex(), 0);
    typeBox.removeAllItems();
    for (String item : cash ? CASH_SIDES : TRADE_SIDES) {
      typeBox.addItem(item);
    }
    typeBox.setSelectedIndex(side);
    typeCaption.setText(cash ? "Deposit or withdraw" : "Buy or sell");
    quantityCaption.setText(cash ? "Amount ($)" : "Quantity");
    priceCaption.setText(cash ? "Price" : "Price per share");
    tickerField.setText(cash ? "CASH" : "");
    priceField.setText(cash ? "1.00" : "");
    tickerField.setEnabled(!cash);
    priceField.setEnabled(!cash);
  }

  // ---- building the layout ----

  private JPanel buildHeader() {
    JLabel title = new JLabel("Portfolio Dashboard");
    title.setFont(AppStyle.TITLE);
    title.setForeground(AppStyle.TEXT);
    userLabel.setFont(AppStyle.BASE);
    userLabel.setForeground(AppStyle.MUTED);

    JPanel titles = new JPanel(new GridLayout(2, 1, 0, 2));
    titles.setOpaque(false);
    titles.add(title);
    titles.add(userLabel);

    JPanel header = new JPanel(new BorderLayout());
    header.setOpaque(false);
    header.add(titles, BorderLayout.WEST);
    JPanel right = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
    right.setOpaque(false);
    right.add(refreshButton);
    header.add(right, BorderLayout.EAST);
    return header;
  }

  private JPanel buildSummaryCards() {
    CardPanel totalCard = new CardPanel(new GridLayout(3, 1, 0, 4));
    totalCard.add(AppStyle.caption("TOTAL VALUE"));
    totalLabel.setFont(AppStyle.BIG_NUMBER);
    totalLabel.setForeground(AppStyle.TEXT);
    totalCard.add(totalLabel);
    holdingsCountLabel.setFont(AppStyle.SMALL);
    holdingsCountLabel.setForeground(AppStyle.MUTED);
    totalCard.add(holdingsCountLabel);

    CardPanel allocationCard = new CardPanel(new BorderLayout(0, 10));
    allocationCard.add(AppStyle.caption("ALLOCATION BY ASSET CLASS"), BorderLayout.NORTH);
    allocationCard.add(allocationBar, BorderLayout.CENTER);
    allocationLegend.setOpaque(false);
    allocationCard.add(allocationLegend, BorderLayout.SOUTH);

    JPanel row = new JPanel(new GridBagLayout());
    row.setOpaque(false);
    GridBagConstraints c = new GridBagConstraints();
    c.fill = GridBagConstraints.BOTH;
    c.weighty = 1;
    c.weightx = 0.35;
    c.insets = new Insets(0, 0, 0, 8);
    row.add(totalCard, c);
    c.gridx = 1;
    c.weightx = 0.65;
    c.insets = new Insets(0, 8, 0, 0);
    row.add(allocationCard, c);
    return row;
  }

  private JPanel buildForm() {
    CardPanel card = new CardPanel(new BorderLayout(0, 12));
    JLabel title = new JLabel("Add a transaction");
    title.setFont(AppStyle.CARD_TITLE);
    title.setForeground(AppStyle.TEXT);
    card.add(title, BorderLayout.NORTH);

    JPanel fields = new JPanel(new GridBagLayout());
    fields.setOpaque(false);
    GridBagConstraints c = new GridBagConstraints();
    c.anchor = GridBagConstraints.LAST_LINE_START;
    c.fill = GridBagConstraints.HORIZONTAL;
    c.insets = new Insets(0, 0, 0, 12);
    addLabelledField(fields, c, 0, "Ticker", tickerField, 1.0);
    addLabelledField(fields, c, 1, "Buy or sell", typeBox, 0.6);
    addLabelledField(fields, c, 2, "Quantity", quantityField, 0.8);
    addLabelledField(fields, c, 3, "Price per share", priceField, 1.0);
    addLabelledField(fields, c, 4, "Date (YYYY-MM-DD)", dateField, 1.2);
    tickerField.setToolTipText("Security ticker symbol, e.g. AAPL, MSFT, BND, RY.TRT");
    quantityField.setToolTipText("Number of shares, e.g. 10 or 2.5");
    priceField.setToolTipText("Execution price per share, e.g. 150.00");
    dateField.setToolTipText("Trade date in YYYY-MM-DD format");
    refreshButton.setToolTipText("Fetch the latest market prices for your holdings");
    c.gridx = 5;
    addLabelledField(fields, c, 0, AppStyle.caption("Asset type"), assetTypeBox, 0.9);
    addLabelledField(fields, c, 1, AppStyle.caption("Ticker"), tickerField, 0.9);
    addLabelledField(fields, c, 2, typeCaption, typeBox, 0.8);
    addLabelledField(fields, c, 3, quantityCaption, quantityField, 0.8);
    addLabelledField(fields, c, 4, priceCaption, priceField, 0.9);
    addLabelledField(fields, c, 5, AppStyle.caption("Date (YYYY-MM-DD)"), dateField, 1.1);
    assetTypeBox.addActionListener(e -> applyAssetType());
    c.gridx = 6;
    c.gridy = 1;
    c.weightx = 0;
    c.insets = new Insets(0, 4, 0, 0);
    fields.add(addButton, c);
    card.add(fields, BorderLayout.CENTER);

    messageLabel.setFont(AppStyle.BASE);
    messageLabel.setOpaque(true);
    messageLabel.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
    messageLabel.setVisible(false);
    card.add(messageLabel, BorderLayout.SOUTH);
    return card;
  }

  private JPanel buildHoldings() {
    final CardPanel card = new CardPanel(new BorderLayout(0, 12));
    JPanel headerRow = new JPanel(new BorderLayout());
    headerRow.setOpaque(false);
    JLabel title = new JLabel("Holdings");
    title.setFont(AppStyle.CARD_TITLE);
    title.setForeground(AppStyle.TEXT);
    title.setLabelFor(holdingsTable);
    headerRow.add(title, BorderLayout.WEST);
    JLabel tableHint = new JLabel("Click a column to sort  ·  Double-click a row to trade");
    tableHint.setFont(AppStyle.SMALL);
    tableHint.setForeground(AppStyle.MUTED);
    headerRow.add(tableHint, BorderLayout.EAST);
    card.add(headerRow, BorderLayout.NORTH);

    holdingsTable.setFont(AppStyle.BASE);
    holdingsTable.setRowHeight(30);
    holdingsTable.setShowVerticalLines(false);
    holdingsTable.setGridColor(AppStyle.CARD_BORDER);
    holdingsTable.setIntercellSpacing(new Dimension(0, 1));
    holdingsTable.setFillsViewportHeight(true);
    holdingsTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    holdingsTable.getTableHeader().setReorderingAllowed(false);
    styleHeader(holdingsTable.getTableHeader());
    holdingsTable.setDefaultRenderer(Object.class, new HoldingCellRenderer());
    holdingsTable.setPreferredScrollableViewportSize(new Dimension(640, 6 * 30));

    TableRowSorter<DefaultTableModel> sorter = new TableRowSorter<>(holdingsModel);
    Comparator<Object> numericComparator = Comparator.comparingDouble(DashboardView::parseNumeric);
    sorter.setComparator(2, numericComparator);
    sorter.setComparator(3, numericComparator);
    sorter.setComparator(4, numericComparator);
    holdingsTable.setRowSorter(sorter);
    holdingsTable.addMouseListener(
        new MouseAdapter() {
          @Override
          public void mouseClicked(MouseEvent e) {
            if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
              prefillFromSelectedHolding();
            }
          }
        });

    JScrollPane scroll = new JScrollPane(holdingsTable);
    scroll.setColumnHeaderView(holdingsTable.getTableHeader());
    scroll.setBorder(BorderFactory.createLineBorder(AppStyle.CARD_BORDER));
    scroll.getViewport().setBackground(Color.WHITE);

    emptyHoldingsLabel.setFont(AppStyle.BASE);
    emptyHoldingsLabel.setForeground(AppStyle.MUTED);
    holdingsArea.setOpaque(false);
    holdingsArea.add(scroll, TABLE_CARD);
    holdingsArea.add(emptyHoldingsLabel, EMPTY_CARD);
    holdingsArea.setPreferredSize(new Dimension(640, 7 * 30));
    card.add(holdingsArea, BorderLayout.CENTER);
    return card;
  }

  private static void styleHeader(JTableHeader header) {
    DefaultTableCellRenderer renderer = new DefaultTableCellRenderer();
    renderer.setFont(AppStyle.SMALL_BOLD);
    header.setDefaultRenderer(
        (table, value, selected, focused, row, column) -> {
          JLabel label =
              (JLabel)
                  renderer.getTableCellRendererComponent(table, value, false, false, row, column);
          label.setFont(AppStyle.SMALL_BOLD);
          label.setForeground(AppStyle.MUTED);
          label.setBackground(AppStyle.TABLE_HEADER);
          label.setOpaque(true);
          label.setHorizontalAlignment(column >= 2 ? SwingConstants.RIGHT : SwingConstants.LEFT);
          label.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
          return label;
        });
    header.setPreferredSize(new Dimension(header.getPreferredSize().width, 32));
  }

  private static void addLabelledField(
      JPanel panel,
      GridBagConstraints c,
      int column,
      JLabel label,
      JComponent field,
      double weight) {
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
  }

  private static JLabel legendItem(String text, Color colour) {
    JLabel label = new JLabel(text);
    label.setFont(AppStyle.BASE);
    label.setForeground(AppStyle.TEXT);
    if (colour != null) {
      label.setIcon(new SwatchIcon(colour));
      label.setIconTextGap(6);
    }
    return label;
  }

  /** Names let tests (and screen readers) find each component. */
  private void nameComponents() {
    userLabel.setName("dashboardUser");
    assetTypeBox.setName("dashboardAssetType");
    tickerField.setName("dashboardTicker");
    typeBox.setName("dashboardType");
    quantityField.setName("dashboardQuantity");
    priceField.setName("dashboardPrice");
    dateField.setName("dashboardDate");
    addButton.setName("dashboardAddButton");
    refreshButton.setName("dashboardRefreshButton");
    messageLabel.setName("dashboardMessage");
    totalLabel.setName("dashboardTotal");
    holdingsCountLabel.setName("dashboardHoldingsCount");
    allocationLegend.setName("dashboardAllocation");
    holdingsTable.setName("dashboardHoldings");
    emptyHoldingsLabel.setName("dashboardHoldingsEmpty");
  }

  private static void onEdt(Runnable update) {
    if (SwingUtilities.isEventDispatchThread()) {
      update.run();
    } else {
      SwingUtilities.invokeLater(update);
    }
  }

  /** Striped rows, numbers right-aligned, and a coloured dot beside each asset class. */
  private static final class HoldingCellRenderer extends DefaultTableCellRenderer {
    @Override
    public Component getTableCellRendererComponent(
        JTable table, Object value, boolean selected, boolean focused, int row, int column) {
      JLabel cell =
          (JLabel) super.getTableCellRendererComponent(table, value, selected, false, row, column);
      cell.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
      cell.setFont(column == 0 ? AppStyle.BASE.deriveFont(Font.BOLD) : AppStyle.BASE);
      cell.setHorizontalAlignment(column >= 2 ? SwingConstants.RIGHT : SwingConstants.LEFT);
      cell.setIcon(column == 1 ? new SwatchIcon(AppStyle.colourFor(String.valueOf(value))) : null);
      cell.setIconTextGap(8);
      if (!selected) {
        cell.setBackground(row % 2 == 0 ? Color.WHITE : AppStyle.TABLE_STRIPE);
        cell.setForeground(AppStyle.TEXT);
      }
      return cell;
    }
  }

  /** A small rounded colour square, used in the legend and the table. */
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
}
