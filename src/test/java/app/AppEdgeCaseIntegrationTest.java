package app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import data_access.AlphaVantageStockDataAccess;
import data_access.DatabaseConnection;
import data_access.DatabaseInflationDataGateway;
import data_access.DatabasePortfolioRepository;
import data_access.DatabaseUserRepository;
import data_access.DemoInflationDataGateway;
import data_access.DemoStockDataAccess;
import data_access.FallbackStockDataAccess;
import data_access.account.Pbkdf2PasswordHasher;
import java.awt.Component;
import java.awt.Container;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import javax.swing.AbstractButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import use_case.PortfolioQuoteCurrency;
import use_case.dashboard.PriceUnavailableException;
import view.account.AccountViewManager;

/**
 * Additional end-to-end integration tests covering selling holdings, mixed-market rejection,
 * cross-tab session isolation, and standalone app demo helpers.
 */
class AppEdgeCaseIntegrationTest {
  private static final LocalDate TODAY = LocalDate.of(2026, 11, 20);
  private static final LocalDate YEAR_AGO = TODAY.minusYears(1);

  @TempDir Path tempDir;

  @Test
  void sellFlowMixedMarketsAndNonDashboardLogoutResetWorkEndToEnd() throws Exception {
    DatabaseConnection database = new DatabaseConnection(tempDir.resolve("edge-integrated.db"));
    DatabaseUserRepository users = new DatabaseUserRepository(database);
    DatabasePortfolioRepository portfolios = new DatabasePortfolioRepository(database);
    DatabaseInflationDataGateway cpiGateway = new DatabaseInflationDataGateway(database);
    DemoStockDataAccess demoStock = new DemoStockDataAccess(TODAY);
    FallbackStockDataAccess marketData =
        new FallbackStockDataAccess(
            new AlphaVantageStockDataAccess(""),
            demoStock,
            cpiGateway,
            new DemoInflationDataGateway(TODAY));

    AccountViewManager screens =
        onEdt(
            () ->
                AccountApp.createScreens(
                    users,
                    new Pbkdf2PasswordHasher(100),
                    portfolios,
                    marketData,
                    marketData,
                    marketData,
                    marketData,
                    marketData));

    // 1. Sign up alice and buy AAPL + BND.
    click(screens, "toSignupButton");
    type(screens, "signupUsername", "alice");
    type(screens, "signupPassword", "secret123");
    click(screens, "signupButton");

    submitTrade(screens, "AAPL", "BUY", "10", "150", YEAR_AGO.toString());
    submitTrade(screens, "BND", "BUY", "10", "70", YEAR_AGO.toString());
    // AAPL: 10 * 190 = 1900; BND: 10 * 72 = 720 -> Total $2,620.00
    assertEquals("$2,620.00", text(screens, "dashboardTotal"));

    // 2. Trying to buy Canadian XIU in a US-quoted portfolio must be rejected cleanly.
    submitTrade(screens, "XIU", "BUY", "5", "38", TODAY.toString());
    assertEquals(PortfolioQuoteCurrency.MIXED_MARKETS, text(screens, "dashboardMessage"));
    assertEquals("$2,620.00", text(screens, "dashboardTotal"));

    // 3. Partially sell AAPL (4 shares) and completely sell BND (10 shares).
    submitTrade(screens, "AAPL", "SELL", "4", "185", TODAY.minusDays(5).toString());
    submitTrade(screens, "BND", "SELL", "10", "72", TODAY.minusDays(5).toString());
    // Remaining: 6 AAPL * $190 = $1,140.00, 1 holding.
    assertEquals("$1,140.00", text(screens, "dashboardTotal"));
    assertEquals("1 holding", text(screens, "dashboardHoldingsCount"));

    // 4. Verify Performance & Rebalance reflect the post-sell holdings.
    JTabbedPane tabs = onEdt(() -> (JTabbedPane) find(screens, "featureTabs"));
    onEdt(
        () -> {
          tabs.setSelectedIndex(2);
          ((JTextField) find(screens, "performanceStart")).setText(YEAR_AGO.toString());
          ((JTextField) find(screens, "performanceEnd")).setText(TODAY.toString());
          ((AbstractButton) find(screens, "performanceCompareButton")).doClick();
          return null;
        });
    assertTrue(text(screens, "performanceSummary").contains("My Portfolio returned"));

    onEdt(
        () -> {
          tabs.setSelectedIndex(3);
          ((AbstractButton) find(screens, "rebalancePlanButton")).doClick();
          return null;
        });
    assertEquals("$1,140.00", text(screens, "rebalanceTotalValue"));
    JTable driftTable = onEdt(() -> (JTable) find(screens, "rebalanceDriftTable"));
    assertTrue(onEdt(driftTable::getRowCount) >= 2);

    // 5. Log out while on the Rebalance tab (index 3) and sign up bob.
    click(screens, "logoutButton");
    click(screens, "toSignupButton");
    type(screens, "signupUsername", "bob");
    type(screens, "signupPassword", "secret123");
    click(screens, "signupButton");

    // AccountApp resets the selected tab to Dashboard (0) via invokeLater; flush EDT and check.
    onEdt(() -> null);
    assertEquals(0, onEdt(tabs::getSelectedIndex));
    assertEquals("$0.00", text(screens, "dashboardTotal"));
    assertTrue(text(screens, "performanceEmpty").startsWith("Choose a benchmark"));
    assertTrue(text(screens, "rebalanceEmpty").startsWith("Enter your target mix"));
    assertEquals(0, onEdt(driftTable::getRowCount));
  }

  @Test
  void standaloneAppDemoFactoriesProduceConsistentData() throws Exception {
    DemoStockDataAccess demoStock = new DemoStockDataAccess(TODAY);
    var perfPortfolio = PerformanceApp.demoPortfolio(demoStock, TODAY);
    assertEquals(3, perfPortfolio.getHoldings().size());

    var rebalancePortfolio = RebalanceApp.demoPortfolio();
    assertEquals(3, rebalancePortfolio.getHoldings().size());
    assertEquals(200.0, RebalanceApp.demoPrices().getCurrentPrice("AAPL"), 1e-6);
    assertThrows(
        PriceUnavailableException.class,
        () -> RebalanceApp.demoPrices().getCurrentPrice("UNKNOWN"));
  }

  private static void submitTrade(
      Container root, String ticker, String type, String qty, String price, String date)
      throws Exception {
    onEdt(
        () -> {
          ((JTextField) find(root, "dashboardTicker")).setText(ticker);
          ((JComboBox<?>) find(root, "dashboardType")).setSelectedItem(type);
          ((JTextField) find(root, "dashboardQuantity")).setText(qty);
          ((JTextField) find(root, "dashboardPrice")).setText(price);
          ((JTextField) find(root, "dashboardDate")).setText(date);
          ((AbstractButton) find(root, "dashboardAddButton")).doClick();
          return null;
        });
  }

  private static void click(Container root, String name) throws Exception {
    onEdt(
        () -> {
          ((AbstractButton) find(root, name)).doClick();
          return null;
        });
  }

  private static void type(Container root, String name, String value) throws Exception {
    onEdt(
        () -> {
          ((JTextComponent) find(root, name)).setText(value);
          return null;
        });
  }

  private static String text(Container root, String name) throws Exception {
    return onEdt(
        () -> {
          Component component = find(root, name);
          return component instanceof JLabel
              ? ((JLabel) component).getText()
              : ((JTextComponent) component).getText();
        });
  }

  private static Component find(Container root, String name) {
    Component found = search(root, name);
    assertNotNull(found, "No component named " + name);
    return found;
  }

  private static Component search(Container parent, String name) {
    for (Component child : parent.getComponents()) {
      if (name.equals(child.getName())) {
        return child;
      }
      if (child instanceof Container) {
        Component found = search((Container) child, name);
        if (found != null) {
          return found;
        }
      }
    }
    return null;
  }

  private static <T> T onEdt(Supplier<T> work) throws Exception {
    AtomicReference<T> result = new AtomicReference<>();
    SwingUtilities.invokeAndWait(() -> result.set(work.get()));
    return result.get();
  }
}
