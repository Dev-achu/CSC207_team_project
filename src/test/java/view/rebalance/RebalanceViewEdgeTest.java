package view.rebalance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.RebalanceApp;
import data_access.InMemoryPortfolioRepository;
import interface_adapter.account.LoggedInState;
import interface_adapter.account.LoggedInViewModel;
import java.awt.Component;
import java.awt.Container;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import javax.swing.AbstractButton;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

/** Edge-case and regression tests for {@link RebalanceView}. */
class RebalanceViewEdgeTest {

  @Test
  void negativeTargetsDoNotShowReadyAndNearIntegerSumHasNoTrailingDecimalPoint() throws Exception {
    InMemoryPortfolioRepository portfolios = new InMemoryPortfolioRepository();
    portfolios.save(RebalanceApp.demoPortfolio());
    LoggedInViewModel session = new LoggedInViewModel();
    RebalanceView view =
        onEdt(() -> RebalanceApp.createView(portfolios, RebalanceApp.demoPrices(), session));
    logIn(session, "demo");

    // 110 + (-10) sums to 100, but must NEVER say "(ready)"!
    onEdt(
        () -> {
          ((JTextField) find(view, "rebalanceTargetSTOCK")).setText("110");
          ((JTextField) find(view, "rebalanceTargetBOND")).setText("-10");
          ((JTextField) find(view, "rebalanceTargetCOMMODITY")).setText("0");
          ((JTextField) find(view, "rebalanceTargetCASH")).setText("0");
          return null;
        });
    String negTotal = labelText(view, "rebalanceTargetTotal");
    assertFalse(
        negTotal.contains("ready"), "Negative targets must not be marked ready: " + negTotal);
    assertTrue(negTotal.contains("cannot be negative"));

    // 100.004 should format cleanly as "100%", NOT "100.%".
    onEdt(
        () -> {
          ((JTextField) find(view, "rebalanceTargetSTOCK")).setText("60.004");
          ((JTextField) find(view, "rebalanceTargetBOND")).setText("40");
          return null;
        });
    assertEquals("Total: 100% (ready)", labelText(view, "rebalanceTargetTotal"));

    // Invalid number updates total label to prompt user.
    onEdt(
        () -> {
          ((JTextField) find(view, "rebalanceTargetSTOCK")).setText("abc");
          return null;
        });
    assertEquals("Total: check your numbers", labelText(view, "rebalanceTargetTotal"));
  }

  @Test
  void resetClearsErrorBannerPercentSignsWorkAndLoggedOutPlanShowsError() throws Exception {
    InMemoryPortfolioRepository portfolios = new InMemoryPortfolioRepository();
    portfolios.save(RebalanceApp.demoPortfolio());
    LoggedInViewModel session = new LoggedInViewModel();
    RebalanceView view =
        onEdt(() -> RebalanceApp.createView(portfolios, RebalanceApp.demoPrices(), session));

    // Clicking Plan while logged out shows an error.
    onEdt(
        () -> {
          ((AbstractButton) find(view, "rebalancePlanButton")).doClick();
          return null;
        });
    assertEquals("Please log in to plan a rebalance.", labelText(view, "rebalanceMessage"));

    logIn(session, "demo");

    // Invalid threshold triggers error banner, then Reset clears both fields and error banner.
    onEdt(
        () -> {
          ((JTextField) find(view, "rebalanceThreshold")).setText("bad");
          ((AbstractButton) find(view, "rebalancePlanButton")).doClick();
          return null;
        });
    assertTrue(onEdt(() -> find(view, "rebalanceMessage").isVisible()));
    assertTrue(labelText(view, "rebalanceMessage").contains("drift threshold"));

    onEdt(
        () -> {
          ((AbstractButton) find(view, "rebalanceResetButton")).doClick();
          return null;
        });
    assertFalse(onEdt(() -> find(view, "rebalanceMessage").isVisible()));
    assertEquals("5", onEdt(() -> ((JTextField) find(view, "rebalanceThreshold")).getText()));

    // Trailing '%' signs in target & threshold fields are accepted cleanly.
    onEdt(
        () -> {
          ((JTextField) find(view, "rebalanceTargetSTOCK")).setText("60%");
          ((JTextField) find(view, "rebalanceTargetBOND")).setText("30 %");
          ((JTextField) find(view, "rebalanceTargetCOMMODITY")).setText("0%");
          ((JTextField) find(view, "rebalanceTargetCASH")).setText("10%");
          ((JTextField) find(view, "rebalanceThreshold")).setText("5%");
          ((AbstractButton) find(view, "rebalancePlanButton")).doClick();
          return null;
        });
    assertEquals("$11,500.00", labelText(view, "rebalanceTotalValue"));
    JTable driftTable = onEdt(() -> (JTable) find(view, "rebalanceDriftTable"));
    assertTrue(onEdt(driftTable::getRowCount) > 0);

    // Logging out clears the underlying table models so stale data cannot leak.
    onEdt(
        () -> {
          session.setState(new LoggedInState());
          session.firePropertyChanged();
          return null;
        });
    assertEquals(0, onEdt(driftTable::getRowCount));
  }

  private static void logIn(LoggedInViewModel session, String username) throws Exception {
    onEdt(
        () -> {
          LoggedInState state = new LoggedInState();
          state.setUsername(username);
          session.setState(state);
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
