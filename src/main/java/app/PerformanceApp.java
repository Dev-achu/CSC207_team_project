package app;

import data_access.DemoInflationDataGateway;
import data_access.DemoStockDataAccess;
import data_access.InMemoryPortfolioRepository;
import entity.Portfolio;
import entity.Transaction;
import entity.TransactionType;
import interface_adapter.account.LoggedInState;
import interface_adapter.account.LoggedInViewModel;
import interface_adapter.performance.PerformanceController;
import interface_adapter.performance.PerformancePresenter;
import interface_adapter.performance.PerformanceViewModel;
import java.awt.Dimension;
import java.time.LocalDate;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import use_case.InflationDataGateway;
import use_case.PortfolioRepository;
import use_case.performance.PerformanceInteractor;
import use_case.performance.PerformanceStockDataAccessInterface;
import view.performance.PerformanceView;

/**
 * Wires up the Performance vs. Benchmark &amp; Inflation (UC4) screen.
 *
 * <p>{@link #createView} is what the combined app should call: it takes the shared portfolio
 * repository, a price-history source, a CPI source and the shared logged-in state. {@link #main}
 * runs the screen on its own with demo data and a demo portfolio, so it can be tried without
 * logging in or using any API requests.
 */
public final class PerformanceApp {
  private static final String DEMO_USER = "demo";

  private PerformanceApp() {}

  /** Starts this feature on its own with demo data. */
  public static void main(String[] args) {
    // Plain (not bold) text in Java's default look; the combined app's Main should do this too.
    UIManager.put("swing.boldMetal", Boolean.FALSE);
    SwingUtilities.invokeLater(
        () -> {
          DemoStockDataAccess demoData = new DemoStockDataAccess();
          PortfolioRepository portfolios = new InMemoryPortfolioRepository();
          portfolios.save(demoPortfolio(demoData, LocalDate.now()));

          LoggedInViewModel session = new LoggedInViewModel();
          final PerformanceView view =
              createView(portfolios, demoData, new DemoInflationDataGateway(), session);

          LoggedInState demoUser = new LoggedInState();
          demoUser.setUserId(DEMO_USER);
          demoUser.setUsername(DEMO_USER);
          session.setState(demoUser);
          session.firePropertyChanged();

          JFrame window = new JFrame("Performance - Demo");
          window.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
          window.setContentPane(view);
          window.pack();
          window.setMinimumSize(new Dimension(820, 680));
          window.setSize(new Dimension(980, 800));
          window.setLocationRelativeTo(null);
          window.setVisible(true);
        });
  }

  /**
   * Builds the performance screen and connects it to its use case.
   *
   * @param portfolios the shared portfolio repository
   * @param stockData where price history and benchmark data come from
   * @param inflation where CPI data comes from
   * @param session the shared logged-in state
   * @return the ready-to-show performance screen
   */
  public static PerformanceView createView(
      PortfolioRepository portfolios,
      PerformanceStockDataAccessInterface stockData,
      InflationDataGateway inflation,
      LoggedInViewModel session) {
    PerformanceViewModel viewModel = new PerformanceViewModel();
    PerformancePresenter presenter = new PerformancePresenter(viewModel);
    PerformanceController controller =
        new PerformanceController(
            new PerformanceInteractor(portfolios, stockData, inflation, presenter));
    return new PerformanceView(controller, viewModel, session);
  }

  /**
   * A demo portfolio bought about 18 months before {@code today}, priced with the demo price
   * history, so a one-year comparison has results.
   *
   * @param demoData the demo price source
   * @param today the demo's "today"
   * @return a portfolio owned by the demo user
   */
  public static Portfolio demoPortfolio(DemoStockDataAccess demoData, LocalDate today) {
    LocalDate bought = today.minusMonths(18);
    Portfolio portfolio = new Portfolio("demo-portfolio", DEMO_USER, "Demo Portfolio");
    portfolio.addTransaction(
        new Transaction(
            "demo-1",
            demoData.findSecurity("AAPL"),
            TransactionType.BUY,
            10,
            demoData.priceOn("AAPL", bought),
            bought));
    portfolio.addTransaction(
        new Transaction(
            "demo-2",
            demoData.findSecurity("BND"),
            TransactionType.BUY,
            40,
            demoData.priceOn("BND", bought),
            bought));
    portfolio.addTransaction(
        new Transaction(
            "demo-3",
            demoData.findSecurity("GLD"),
            TransactionType.BUY,
            5,
            demoData.priceOn("GLD", bought),
            bought));
    return portfolio;
  }
}
