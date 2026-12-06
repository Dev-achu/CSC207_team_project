package view.performance;

import interface_adapter.account.LoggedInState;
import interface_adapter.account.LoggedInViewModel;
import interface_adapter.performance.PerformanceController;
import interface_adapter.performance.PerformanceState;
import interface_adapter.performance.PerformanceViewModel;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import view.common.AppStyle;
import view.common.CardPanel;
import view.common.SessionTask;
import view.common.StyledButton;

/**
 * The Performance vs. Benchmark &amp; Inflation screen (UC4).
 *
 * <p>Layout, top to bottom: a header; a form to choose a benchmark and date range; then the
 * results: three cards (your return, the benchmark's return, inflation), a verdict with a
 * one-sentence summary, and a line chart.
 *
 * <p>Like every View, it only reads input, calls the controller, and displays the state in its
 * ViewModel. It uses the shared look in {@code view.common} so it matches the dashboard.
 *
 * <p>Accessibility: every result is shown as text; the verdicts say "Beat" or "Trailed" in words,
 * not only with colour; the chart lines also differ in style (inflation is dashed).
 */
public class PerformanceView extends JPanel {
  /** Benchmarks the user can pick: what is shown, and the symbol sent to the use case. */
  private static final String[] BENCHMARK_NAMES = {"S&P 500 (SPY)", "S&P/TSX 60 (XIU)"};

  private static final String[] BENCHMARK_SYMBOLS = {"SPY", "XIU"};

  private static final String RESULTS_CARD = "results";
  private static final String EMPTY_CARD = "empty";
  private static final String NO_RESULTS =
      "Choose a benchmark and a date range, then press Compare.";
  private static final String LOGGED_OUT = "Log in to compare your portfolio's performance.";

  private final PerformanceController controller;
  private final PerformanceViewModel viewModel;
  private final LoggedInViewModel loggedInViewModel;
  private final SessionTask marketTask;

  private final JLabel userLabel = new JLabel(" ");

  private final JComboBox<String> benchmarkBox = new JComboBox<>(BENCHMARK_NAMES);
  private final JTextField startField = new JTextField(9);
  private final JTextField endField = new JTextField(9);
  private final JButton compareButton = new StyledButton("Compare", true);
  private final JLabel messageLabel = new JLabel(" ");

  private final JLabel portfolioReturnLabel = new JLabel("-");
  private final JLabel portfolioRealLabel = new JLabel(" ");
  private final JLabel benchmarkTitleLabel = AppStyle.caption("BENCHMARK");
  private final JLabel benchmarkReturnLabel = new JLabel("-");
  private final JLabel benchmarkRealLabel = new JLabel(" ");
  private final JLabel inflationLabel = new JLabel("-");
  private final JLabel benchmarkBadge = new JLabel(" ");
  private final JLabel inflationBadge = new JLabel(" ");
  private final JTextArea summaryText = new JTextArea();
  private final JLabel dateRangeLabel = new JLabel(" ");
  private final JLabel benchmarkLegend = new JLabel("Benchmark");
  private final ReturnChart chart = new ReturnChart();

  private final JLabel emptyLabel = new JLabel(NO_RESULTS, SwingConstants.CENTER);
  private final CardLayout resultCards = new CardLayout();
  private final JPanel resultArea = new JPanel(resultCards);

  /**
   * Creates the performance screen.
   *
   * @param controller starts the performance comparison use case
   * @param viewModel holds what this screen displays
   * @param loggedInViewModel says who is logged in
   */
  public PerformanceView(
      PerformanceController controller,
      PerformanceViewModel viewModel,
      LoggedInViewModel loggedInViewModel) {
    super(new BorderLayout());
    this.controller = controller;
    this.viewModel = viewModel;
    this.loggedInViewModel = loggedInViewModel;
    marketTask = new SessionTask(loggedInViewModel);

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
    resultArea.add(buildResults(), RESULTS_CARD);
    resultArea.add(emptyCard, EMPTY_CARD);
    add(resultArea, BorderLayout.CENTER);

    compareButton.addActionListener(e -> compare());
    startField.addActionListener(e -> compare());
    endField.addActionListener(e -> compare());
    viewModel.addPropertyChangeListener(
        e -> marketTask.publishForOwner(() -> show((PerformanceState) e.getNewValue())));
    loggedInViewModel.addPropertyChangeListener(
        e -> onEdt(() -> sessionChanged((LoggedInState) e.getNewValue())));

    resetForm();
    sessionChanged(loggedInViewModel.getState());
  }

  /** Keeps provider and repository requests off Swing's event thread in the integrated app. */
  public void enableBackgroundMarketData() {
    marketTask.enableBackground();
  }

  // ---- actions ----

  /** Reads the form and asks the controller to compare. */
  private void compare() {
    if (marketTask.isRunning()) {
      return;
    }
    String username = loggedInViewModel.getState().getUsername();
    if (username.isEmpty()) {
      showError("Please log in to compare your performance.");
      return;
    }
    LocalDate start;
    LocalDate end;
    try {
      start = LocalDate.parse(startField.getText().trim());
      end = LocalDate.parse(endField.getText().trim());
    } catch (DateTimeParseException e) {
      showError("Dates must look like 2026-11-29 (year-month-day).");
      return;
    }
    String benchmark = BENCHMARK_SYMBOLS[benchmarkBox.getSelectedIndex()];
    marketTask.run(
        () -> controller.execute(username, start, end, benchmark),
        busy -> {
          compareButton.setEnabled(!busy);
          compareButton.setText(busy ? "Comparing..." : "Compare");
        },
        () -> showError("Unable to compare portfolio performance."));
  }

  /** Clears old results when someone logs in or out. */
  private void sessionChanged(LoggedInState session) {
    viewModel.setState(new PerformanceState());
    resetForm();
    hideBanner();
    chart.clear();
    if (session.isLoggedIn()) {
      userLabel.setText("Signed in as " + session.getUsername());
      emptyLabel.setText(NO_RESULTS);
    } else {
      userLabel.setText("Not signed in");
      emptyLabel.setText(LOGGED_OUT);
    }
    resultCards.show(resultArea, EMPTY_CARD);
  }

  // ---- displaying the state ----

  /** Displays the state the presenter put in the ViewModel. */
  private void show(PerformanceState state) {
    if (!state.getError().isEmpty()) {
      // Keep any earlier results on screen; just explain what went wrong.
      showError(state.getError());
      return;
    }
    hideBanner();

    String benchmarkName = state.getBenchmarkName();
    portfolioReturnLabel.setText(state.getPortfolioNominalReturn());
    portfolioRealLabel.setText(state.getPortfolioRealReturn() + " after inflation");
    benchmarkTitleLabel.setText(benchmarkName.toUpperCase());
    benchmarkReturnLabel.setText(state.getBenchmarkNominalReturn());
    benchmarkRealLabel.setText(state.getBenchmarkRealReturn() + " after inflation");
    inflationLabel.setText(state.getInflationRate());

    setBadge(
        benchmarkBadge,
        state.isBeatingBenchmark(),
        "Beat " + benchmarkName,
        "Trailed " + benchmarkName);
    setBadge(inflationBadge, state.isBeatingInflation(), "Beat inflation", "Trailed inflation");
    summaryText.setText(state.getSummary());
    dateRangeLabel.setText(state.getDateRange());
    benchmarkLegend.setText(benchmarkName);

    chart.setData(
        state.getChartDates(),
        state.getPortfolioSeries(),
        state.getBenchmarkSeries(),
        state.getInflationSeries());
    resultCards.show(resultArea, RESULTS_CARD);
  }

  private static void setBadge(JLabel badge, boolean good, String goodText, String badText) {
    badge.setText(good ? goodText : badText);
    badge.setForeground(good ? AppStyle.SUCCESS_TEXT : AppStyle.ERROR_TEXT);
    badge.setBackground(good ? AppStyle.SUCCESS_BACKGROUND : AppStyle.ERROR_BACKGROUND);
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
    LocalDate today = LocalDate.now();
    benchmarkBox.setSelectedIndex(0);
    // Default to 3 months so comparisons reuse cached daily closes without extra weekly calls.
    startField.setText(today.minusMonths(3).toString());
    endField.setText(today.toString());
  }

  // ---- building the layout ----

  private JPanel buildHeader() {
    JLabel title = new JLabel("Performance");
    title.setFont(AppStyle.TITLE);
    title.setForeground(AppStyle.TEXT);
    JLabel subtitle = new JLabel("Compare your returns with a market index and with inflation");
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
    final CardPanel card = new CardPanel(new BorderLayout(0, 12));
    JPanel titleRow = new JPanel(new BorderLayout());
    titleRow.setOpaque(false);
    JLabel title = new JLabel("Compare your returns");
    title.setFont(AppStyle.CARD_TITLE);
    title.setForeground(AppStyle.TEXT);
    titleRow.add(title, BorderLayout.WEST);

    JPanel presets = new JPanel(new FlowLayout(FlowLayout.TRAILING, 6, 0));
    presets.setOpaque(false);
    presets.add(AppStyle.caption("RANGE:"));
    presets.add(rangeChip("1M", () -> applyRange(LocalDate.now().minusMonths(1))));
    presets.add(rangeChip("3M", () -> applyRange(LocalDate.now().minusMonths(3))));
    presets.add(rangeChip("6M", () -> applyRange(LocalDate.now().minusMonths(6))));
    presets.add(
        rangeChip("YTD", () -> applyRange(LocalDate.of(LocalDate.now().getYear(), 1, 1))));
    presets.add(rangeChip("1Y", () -> applyRange(LocalDate.now().minusYears(1))));
    titleRow.add(presets, BorderLayout.EAST);
    card.add(titleRow, BorderLayout.NORTH);

    JPanel fields = new JPanel(new GridBagLayout());
    fields.setOpaque(false);
    GridBagConstraints c = new GridBagConstraints();
    c.anchor = GridBagConstraints.LAST_LINE_START;
    c.fill = GridBagConstraints.HORIZONTAL;
    addLabelledField(fields, c, 0, "Benchmark", benchmarkBox, 1.4);
    addLabelledField(fields, c, 1, "Start date (YYYY-MM-DD)", startField, 1.0);
    addLabelledField(fields, c, 2, "End date (YYYY-MM-DD)", endField, 1.0);
    benchmarkBox.setToolTipText("Market index to compare your portfolio against");
    startField.setToolTipText("Comparison start date (YYYY-MM-DD)");
    endField.setToolTipText("Comparison end date (YYYY-MM-DD)");
    c.gridx = 3;
    c.gridy = 1;
    c.weightx = 0;
    c.insets = new Insets(0, 4, 0, 0);
    fields.add(compareButton, c);
    card.add(fields, BorderLayout.CENTER);

    messageLabel.setFont(AppStyle.BASE);
    messageLabel.setOpaque(true);
    messageLabel.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
    messageLabel.setVisible(false);
    card.add(messageLabel, BorderLayout.SOUTH);
    return card;
  }

  private JButton rangeChip(String label, Runnable action) {
    JButton chip = AppStyle.chipButton(label);
    chip.setName("performancePreset" + label);
    chip.setToolTipText("Set date range to " + label);
    chip.addActionListener(e -> action.run());
    return chip;
  }

  private void applyRange(LocalDate start) {
    startField.setText(start.toString());
    endField.setText(LocalDate.now().toString());
  }

  private JPanel buildResults() {
    // Three stat cards in a row.
    JPanel stats = new JPanel(new GridLayout(1, 3, 16, 0));
    stats.setOpaque(false);
    stats.add(
        statCard(
            AppStyle.caption("YOUR PORTFOLIO"),
            portfolioReturnLabel,
            portfolioRealLabel,
            ReturnChart.PORTFOLIO_COLOUR));
    stats.add(
        statCard(
            benchmarkTitleLabel,
            benchmarkReturnLabel,
            benchmarkRealLabel,
            ReturnChart.BENCHMARK_COLOUR));
    JLabel inflationNote = new JLabel("Consumer Price Index");
    stats.add(
        statCard(
            AppStyle.caption("INFLATION (CPI)"),
            inflationLabel,
            inflationNote,
            ReturnChart.INFLATION_COLOUR));

    // Verdict badges and the one-sentence summary.
    final CardPanel verdict = new CardPanel(new BorderLayout(0, 10));
    JPanel badges = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
    badges.setOpaque(false);
    styleBadge(benchmarkBadge);
    styleBadge(inflationBadge);
    badges.add(benchmarkBadge);
    badges.add(Box.createHorizontalStrut(10));
    badges.add(inflationBadge);
    verdict.add(badges, BorderLayout.NORTH);
    summaryText.setFont(AppStyle.BASE);
    summaryText.setForeground(AppStyle.TEXT);
    summaryText.setEditable(false);
    summaryText.setFocusable(false);
    summaryText.setOpaque(false);
    summaryText.setLineWrap(true);
    summaryText.setWrapStyleWord(true);
    summaryText.setBorder(null);
    verdict.add(summaryText, BorderLayout.CENTER);

    JPanel upper = new JPanel(new GridBagLayout());
    upper.setOpaque(false);
    GridBagConstraints c = new GridBagConstraints();
    c.gridx = 0;
    c.weightx = 1;
    c.fill = GridBagConstraints.HORIZONTAL;
    c.insets = new Insets(0, 0, 16, 0);
    upper.add(stats, c);
    upper.add(verdict, c);

    // The chart, with a legend that names every line in words.
    final CardPanel chartCard = new CardPanel(new BorderLayout(0, 10));
    JPanel chartHeader = new JPanel(new BorderLayout());
    chartHeader.setOpaque(false);
    JLabel chartTitle = new JLabel("Cumulative return");
    chartTitle.setFont(AppStyle.CARD_TITLE);
    chartTitle.setForeground(AppStyle.TEXT);
    chartHeader.add(chartTitle, BorderLayout.WEST);
    dateRangeLabel.setFont(AppStyle.SMALL);
    dateRangeLabel.setForeground(AppStyle.MUTED);
    chartHeader.add(dateRangeLabel, BorderLayout.EAST);
    chartCard.add(chartHeader, BorderLayout.NORTH);
    chartCard.add(chart, BorderLayout.CENTER);
    JPanel legend = new JPanel(new FlowLayout(FlowLayout.LEADING, 16, 0));
    legend.setOpaque(false);
    legend.add(legendItem(new JLabel("Your portfolio"), ReturnChart.PORTFOLIO_COLOUR, false));
    legend.add(legendItem(benchmarkLegend, ReturnChart.BENCHMARK_COLOUR, false));
    legend.add(legendItem(new JLabel("Inflation (dashed)"), ReturnChart.INFLATION_COLOUR, true));
    chartCard.add(legend, BorderLayout.SOUTH);

    JPanel results = new JPanel(new BorderLayout());
    results.setOpaque(false);
    results.add(upper, BorderLayout.NORTH);
    results.add(chartCard, BorderLayout.CENTER);
    return results;
  }

  private static CardPanel statCard(JLabel caption, JLabel value, JLabel note, Color accent) {
    CardPanel card = new CardPanel(new GridLayout(3, 1, 0, 4));
    caption.setIcon(new LineIcon(accent, false));
    caption.setIconTextGap(8);
    card.add(caption);
    value.setFont(AppStyle.BIG_NUMBER);
    value.setForeground(AppStyle.TEXT);
    card.add(value);
    note.setFont(AppStyle.SMALL);
    note.setForeground(AppStyle.MUTED);
    card.add(note);
    return card;
  }

  private static void styleBadge(JLabel badge) {
    badge.setFont(AppStyle.SMALL_BOLD);
    badge.setOpaque(true);
    badge.setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));
  }

  private static JLabel legendItem(JLabel label, Color colour, boolean dashed) {
    label.setFont(AppStyle.BASE);
    label.setForeground(AppStyle.TEXT);
    label.setIcon(new LineIcon(colour, dashed));
    label.setIconTextGap(8);
    return label;
  }

  private static void addLabelledField(
      JPanel panel,
      GridBagConstraints c,
      int column,
      String text,
      JComponent field,
      double weight) {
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
  }

  /** Names let tests (and screen readers) find each component. */
  private void nameComponents() {
    userLabel.setName("performanceUser");
    benchmarkBox.setName("performanceBenchmark");
    startField.setName("performanceStart");
    endField.setName("performanceEnd");
    compareButton.setName("performanceCompareButton");
    messageLabel.setName("performanceMessage");
    portfolioReturnLabel.setName("performancePortfolioReturn");
    portfolioRealLabel.setName("performancePortfolioReal");
    benchmarkTitleLabel.setName("performanceBenchmarkTitle");
    benchmarkReturnLabel.setName("performanceBenchmarkReturn");
    benchmarkRealLabel.setName("performanceBenchmarkReal");
    inflationLabel.setName("performanceInflation");
    benchmarkBadge.setName("performanceBenchmarkBadge");
    inflationBadge.setName("performanceInflationBadge");
    summaryText.setName("performanceSummary");
    emptyLabel.setName("performanceEmpty");
    chart.setName("performanceChart");
  }

  private static void onEdt(Runnable update) {
    if (SwingUtilities.isEventDispatchThread()) {
      update.run();
    } else {
      SwingUtilities.invokeLater(update);
    }
  }

  /** A short line sample (solid or dashed) used in the legend and card titles. */
  private static final class LineIcon implements Icon {
    private final Color colour;
    private final boolean dashed;

    LineIcon(Color colour, boolean dashed) {
      this.colour = colour;
      this.dashed = dashed;
    }

    @Override
    public void paintIcon(Component c, Graphics g, int x, int y) {
      Graphics2D g2 = (Graphics2D) g.create();
      g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g2.setColor(colour);
      g2.setStroke(
          dashed
              ? new BasicStroke(
                  2.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10f, new float[] {4f, 3f}, 0f)
              : new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      int mid = y + getIconHeight() / 2;
      g2.drawLine(x + 1, mid, x + getIconWidth() - 1, mid);
      g2.dispose();
    }

    @Override
    public int getIconWidth() {
      return 18;
    }

    @Override
    public int getIconHeight() {
      return 10;
    }
  }
}
