package app;

import data_access.DemoStockDataAccess;
import data_access.FilePortfolioRepository;
import interface_adapter.account.LoggedInState;
import interface_adapter.account.LoggedInViewModel;
import interface_adapter.dashboard.AddTransactionController;
import interface_adapter.dashboard.DashboardPresenter;
import interface_adapter.dashboard.DashboardViewModel;
import interface_adapter.dashboard.DeleteTransactionController;
import interface_adapter.dashboard.LoadDashboardController;
import java.awt.Dimension;
import java.nio.file.Path;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import use_case.PortfolioRepository;
import use_case.dashboard.AddTransactionInteractor;
import use_case.dashboard.DashboardStockDataAccessInterface;
import use_case.dashboard.DeleteTransactionInteractor;
import use_case.dashboard.LoadDashboardInteractor;
import view.dashboard.DashboardView;

/**
 * Wires up the Portfolio Dashboard (UC2) screen.
 *
 * <p>{@link #createView} is what the combined app should call: it takes the shared portfolio
 * repository, a price source and the shared logged-in state. {@link #main} runs the screen on its
 * own with demo prices and a demo user, so it can be tried without logging in or using any API
 * requests. Portfolios are saved to {@code portfolios.json}, so they are still there next time.
 */
public final class DashboardApp {
  private static final String DEMO_USER = "demo";
  private static final Path PORTFOLIOS_FILE = Path.of("portfolios.json");

  private DashboardApp() {}

  /** Starts this feature on its own with demo data. */
  public static void main(String[] args) {
    // Plain (not bold) text in Java's default look; the combined app's Main should do this too.
    UIManager.put("swing.boldMetal", Boolean.FALSE);
    SwingUtilities.invokeLater(
        () -> {
          LoggedInViewModel session = new LoggedInViewModel();
          final DashboardView view =
              createView(
                  new FilePortfolioRepository(PORTFOLIOS_FILE), new DemoStockDataAccess(), session);

          LoggedInState demoUser = new LoggedInState();
          demoUser.setUserId(DEMO_USER);
          demoUser.setUsername(DEMO_USER);
          session.setState(demoUser);
          session.firePropertyChanged();

          JFrame window = new JFrame("Portfolio Dashboard - Demo");
          window.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
          window.setContentPane(view);
          window.pack();
          window.setMinimumSize(new Dimension(820, 640));
          window.setSize(new Dimension(960, 760));
          window.setLocationRelativeTo(null);
          window.setVisible(true);
        });
  }

  /**
   * Builds the dashboard screen and connects it to its use cases.
   *
   * @param portfolios the shared portfolio repository
   * @param stockData where security details and current prices come from
   * @param session the shared logged-in state; the dashboard loads when a user logs in
   * @return the ready-to-show dashboard screen
   */
  public static DashboardView createView(
      PortfolioRepository portfolios,
      DashboardStockDataAccessInterface stockData,
      LoggedInViewModel session) {
    DashboardViewModel viewModel = new DashboardViewModel();
    DashboardPresenter presenter = new DashboardPresenter(viewModel);
    AddTransactionController addController =
        new AddTransactionController(
            new AddTransactionInteractor(portfolios, stockData, presenter));
    LoadDashboardController loadController =
        new LoadDashboardController(new LoadDashboardInteractor(portfolios, stockData, presenter));
    DeleteTransactionController deleteController =
        new DeleteTransactionController(
            new DeleteTransactionInteractor(portfolios, stockData, presenter));
    return new DashboardView(addController, loadController, deleteController, viewModel, session);
  }
}
