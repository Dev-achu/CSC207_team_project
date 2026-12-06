package view.dashboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.DashboardApp;
import data_access.DemoStockDataAccess;
import data_access.InMemoryPortfolioRepository;
import entity.AssetClass;
import entity.Portfolio;
import entity.Security;
import entity.Transaction;
import entity.TransactionType;
import interface_adapter.account.LoggedInState;
import interface_adapter.account.LoggedInViewModel;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import javax.swing.AbstractButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import use_case.PortfolioDataAccessException;
import use_case.PortfolioRepository;

/** Unit tests for {@link AllocationBar} and edge cases in {@link DashboardView}. */
class AllocationBarAndDashboardEdgeTest {

  @Test
  void allocationBarUpdatesAccessibleDescriptionTooltipAndPaintsCleanly() throws Exception {
    onEdt(
        () -> {
          AllocationBar bar = new AllocationBar();
          bar.setSize(300, 16);

          bar.setPercentages(Map.of());
          assertEquals(
              "Allocation: no holdings", bar.getAccessibleContext().getAccessibleDescription());
          paintToImage(bar);

          Map<String, Double> split = new LinkedHashMap<>();
          split.put("STOCK", 60.0);
          split.put("BOND", 40.0);
          bar.setPercentages(split);
          String desc = bar.getAccessibleContext().getAccessibleDescription();
          assertTrue(desc.contains("STOCK 60.0%"));
          assertTrue(desc.contains("BOND 40.0%"));
          assertEquals(desc, bar.getToolTipText());
          paintToImage(bar);
          return null;
        });
  }

  @Test
  void dashboardDoesNotLeakPreviousUsersHoldingsWhenNextUsersLoadFails() throws Exception {
    Security apple = new Security("AAPL", "Apple Inc.", AssetClass.STOCK);
    Portfolio alicePortfolio = new Portfolio("p1", "alice", "My Portfolio");
    alicePortfolio.addTransaction(
        new Transaction("t1", apple, TransactionType.BUY, 10, 150, LocalDate.of(2026, 1, 5)));

    PortfolioRepository failingForBob =
        new PortfolioRepository() {
          @Override
          public Portfolio findByOwner(String username) {
            if ("bob".equals(username)) {
              throw new PortfolioDataAccessException("Disk failure");
            }
            return "alice".equals(username) ? alicePortfolio : null;
          }

          @Override
          public void save(Portfolio portfolio) {}
        };

    LoggedInViewModel session = new LoggedInViewModel();
    DashboardView view =
        onEdt(
            () ->
                DashboardApp.createView(
                    failingForBob, new DemoStockDataAccess(LocalDate.of(2026, 11, 20)), session));

    logIn(session, "alice");
    assertEquals("$1,900.00", labelText(view, "dashboardTotal"));
    assertEquals("1 holding", labelText(view, "dashboardHoldingsCount"));

    // Log out alice, then log in bob whose load fails -> bob must NOT see alice's holdings!
    logOut(session);
    logIn(session, "bob");

    assertEquals(
        "Could not load your portfolio. Please try again.", labelText(view, "dashboardMessage"));
    assertEquals("$0.00", labelText(view, "dashboardTotal"));
    assertEquals(0, onEdt(() -> ((JTable) find(view, "dashboardHoldings")).getRowCount()));
  }

  @Test
  void dashboardRefreshNonNumericPriceAndSellAllWorkProperly() throws Exception {
    InMemoryPortfolioRepository repo = new InMemoryPortfolioRepository();
    LoggedInViewModel session = new LoggedInViewModel();
    DashboardView view =
        onEdt(
            () ->
                DashboardApp.createView(
                    repo, new DemoStockDataAccess(LocalDate.of(2026, 11, 20)), session));
    logIn(session, "alice");

    // Non-numeric price validation.
    onEdt(
        () -> {
          ((JTextField) find(view, "dashboardTicker")).setText("AAPL");
          ((JTextField) find(view, "dashboardQuantity")).setText("5");
          ((JTextField) find(view, "dashboardPrice")).setText("abc");
          ((AbstractButton) find(view, "dashboardAddButton")).doClick();
          return null;
        });
    assertTrue(labelText(view, "dashboardMessage").contains("Price must be a number"));

    // Buy 5 AAPL, refresh, then sell all 5.
    onEdt(
        () -> {
          ((JTextField) find(view, "dashboardPrice")).setText("150");
          ((AbstractButton) find(view, "dashboardAddButton")).doClick();
          return null;
        });
    assertEquals("1 holding", labelText(view, "dashboardHoldingsCount"));

    onEdt(
        () -> {
          ((AbstractButton) find(view, "dashboardRefreshButton")).doClick();
          return null;
        });
    assertEquals("$950.00", labelText(view, "dashboardTotal"));

    onEdt(
        () -> {
          ((JTextField) find(view, "dashboardTicker")).setText("AAPL");
          ((JComboBox<?>) find(view, "dashboardType")).setSelectedItem("SELL");
          ((JTextField) find(view, "dashboardQuantity")).setText("5");
          ((JTextField) find(view, "dashboardPrice")).setText("190");
          ((AbstractButton) find(view, "dashboardAddButton")).doClick();
          return null;
        });
    assertEquals("$0.00", labelText(view, "dashboardTotal"));
    assertEquals("0 holdings", labelText(view, "dashboardHoldingsCount"));
  }

  private static void paintToImage(Component component) {
    BufferedImage image = new BufferedImage(320, 40, BufferedImage.TYPE_INT_ARGB);
    Graphics2D g2 = image.createGraphics();
    try {
      component.paint(g2);
    } finally {
      g2.dispose();
    }
  }

  private static void logIn(LoggedInViewModel session, String username) throws Exception {
    onEdt(
        () -> {
          LoggedInState state = new LoggedInState();
          state.setUserId(username + "-id");
          state.setUsername(username);
          session.setState(state);
          session.firePropertyChanged();
          return null;
        });
  }

  private static void logOut(LoggedInViewModel session) throws Exception {
    onEdt(
        () -> {
          session.setState(new LoggedInState());
          session.firePropertyChanged();
          return null;
        });
  }

  private static String labelText(Container root, String name) throws Exception {
    return onEdt(() -> ((JLabel) find(root, name)).getText());
  }

  private static Component find(Container parent, String name) {
    Component found = search(parent, name);
    assertNotNull(found, "Missing component " + name);
    return found;
  }

  private static Component search(Container parent, String name) {
    for (Component child : parent.getComponents()) {
      if (name.equals(child.getName())) {
        return child;
      }
      if (child instanceof Container) {
        Component inside = search((Container) child, name);
        if (inside != null) {
          return inside;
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
