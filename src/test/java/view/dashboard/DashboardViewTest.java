package view.dashboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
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
import java.lang.reflect.InvocationTargetException;
import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import javax.swing.AbstractButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Drives the real dashboard screen, wired by {@link DashboardApp}, the way a user would: typing in
 * fields and clicking buttons. Uses demo prices (AAPL $190, BND $72), so no API requests are made.
 */
class DashboardViewTest {
  private InMemoryPortfolioRepository portfolios;
  private LoggedInViewModel session;
  private DashboardView view;

  @BeforeEach
  void setUp() {
    portfolios = new InMemoryPortfolioRepository();
    session = new LoggedInViewModel();
    view = onEdt(() -> DashboardApp.createView(portfolios, new DemoStockDataAccess(), session));
  }

  @Test
  void loggedOutScreenAsksUserToLogIn() {
    assertEquals("Log in to see your portfolio.", text("dashboardHoldingsEmpty"));
    assertEquals("-", text("dashboardTotal"));
    assertEquals("Not signed in", text("dashboardUser"));
  }

  @Test
  void loggingInLoadsAnEmptyDashboardForNewUser() {
    logIn("ryan");

    assertEquals("$0.00", text("dashboardTotal"));
    assertEquals("Signed in as ryan", text("dashboardUser"));
    assertEquals("No holdings yet", allocation());
    assertTrue(text("dashboardHoldingsEmpty").startsWith("No holdings yet"));
    assertEquals(0, rowCount());
  }

  @Test
  void loggingInShowsExistingPortfolio() {
    Portfolio portfolio = new Portfolio("p1", "ryan", "My Portfolio");
    Security bonds = new Security("BND", "Vanguard Total Bond Market ETF", AssetClass.BOND);
    portfolio.addTransaction(
        new Transaction("t1", bonds, TransactionType.BUY, 10, 70, LocalDate.of(2026, 1, 5)));
    portfolios.save(portfolio);

    logIn("ryan");

    assertEquals("$720.00", text("dashboardTotal"));
    assertEquals("BOND 100.0%", allocation());
  }

  @Test
  void addingABuyUpdatesTheDashboardAndClearsTheForm() {
    logIn("ryan");

    addTransaction("aapl", "BUY", "10", "150", "2026-11-20");

    assertEquals("$1,900.00", text("dashboardTotal"));
    assertEquals("STOCK 100.0%", allocation());
    assertEquals(
        "AAPL | STOCK | 10 | $150.00 | $190.00 | $1,900.00 | +$400.00 (+26.7%)", holdingRow(0));
    assertEquals("", field("dashboardTicker").getText());
    assertEquals("Bought 10 AAPL.", text("dashboardMessage"));
  }

  @Test
  void twoAssetClassesShowAllocationAsText() {
    logIn("ryan");

    addTransaction("AAPL", "BUY", "10", "150", "2026-11-20"); // 10 * 190 = 1900
    addTransaction("BND", "BUY", "100", "70", "2026-11-20"); // 100 * 72 = 7200

    assertEquals("$9,100.00", text("dashboardTotal"));
    assertEquals("STOCK 20.9%   BOND 79.1%", allocation());
    assertEquals("2 holdings", text("dashboardHoldingsCount"));
    assertEquals(2, rowCount());
  }

  @Test
  void textInQuantityShowsErrorAndAddsNothing() {
    logIn("ryan");

    addTransaction("AAPL", "BUY", "ten", "150", "2026-11-20");

    assertTrue(text("dashboardMessage").startsWith("Quantity must be a number"));
    assertTrue(onEdt(() -> find("dashboardMessage").isVisible()));
    assertEquals("$0.00", text("dashboardTotal"));
  }

  @Test
  void badDateShowsError() {
    logIn("ryan");

    addTransaction("AAPL", "BUY", "1", "150", "20/11/2026");

    assertTrue(text("dashboardMessage").startsWith("Date must look like"));
  }

  @Test
  void unknownTickerShowsErrorAndKeepsTheForm() {
    logIn("ryan");

    addTransaction("ZZZZ", "BUY", "1", "10", "2026-11-20");

    assertEquals("Unknown ticker: ZZZZ", text("dashboardMessage"));
    assertEquals("ZZZZ", field("dashboardTicker").getText());
  }

  @Test
  void sellingMoreThanOwnedShowsError() {
    logIn("ryan");
    addTransaction("AAPL", "BUY", "5", "150", "2026-11-20");

    addTransaction("AAPL", "SELL", "6", "190", "2026-11-21");

    assertTrue(text("dashboardMessage").startsWith("Cannot sell"));
    assertEquals("$950.00", text("dashboardTotal"));
  }

  @Test
  void loggingOutClearsTheDashboard() {
    logIn("ryan");
    addTransaction("AAPL", "BUY", "1", "150", "2026-11-20");

    onEdt(
        () -> {
          session.setState(new LoggedInState());
          session.firePropertyChanged();
          return null;
        });

    assertEquals("-", text("dashboardTotal"));
    assertEquals("Log in to see your portfolio.", text("dashboardHoldingsEmpty"));
    assertEquals(0, rowCount());
  }

  @Test
  void choosingCashTurnsTheFormIntoADeposit() {
    logIn("ryan");

    chooseAssetType("Cash");

    assertEquals("CASH", field("dashboardTicker").getText());
    assertFalse(onEdt(() -> field("dashboardTicker").isEnabled()));
    assertEquals("1.00", field("dashboardPrice").getText());
    assertEquals("DEPOSIT", onEdt(() -> ((JComboBox<?>) find("dashboardType")).getItemAt(0)));
  }

  @Test
  void depositingCashAddsACashHolding() {
    logIn("ryan");
    addTransaction("AAPL", "BUY", "10", "150", "2026-11-20"); // 10 * 190 = 1900

    chooseAssetType("Cash");
    addTransaction("CASH", "DEPOSIT", "100", "1.00", "2026-11-21");

    assertEquals("$2,000.00", text("dashboardTotal"));
    assertEquals("STOCK 95.0%   CASH 5.0%", allocation());
    assertTrue(
        holdingRow(1).startsWith("CASH | CASH | 100 | $1.00 | $1.00 | $100.00"), holdingRow(1));
    // The form goes back to normal trades afterwards.
    assertTrue(onEdt(() -> field("dashboardTicker").isEnabled()));
  }

  @Test
  void withdrawingMoreCashThanHeldShowsError() {
    logIn("ryan");
    chooseAssetType("Cash");
    addTransaction("CASH", "DEPOSIT", "50", "1.00", "2026-11-20");

    chooseAssetType("Cash");
    addTransaction("CASH", "WITHDRAW", "80", "1.00", "2026-11-21");

    assertEquals("Cannot withdraw $80.00: you only have $50.00 in cash.", text("dashboardMessage"));
  }

  @Test
  void addingACommodityShowsItAsACommodity() {
    logIn("ryan");

    chooseAssetType("Commodity");
    addTransaction("GLD", "BUY", "2", "230", "2026-11-20"); // 2 * 240 = 480

    assertEquals("COMMODITY 100.0%", allocation());
    assertTrue(holdingRow(0).startsWith("GLD | COMMODITY | 2"), holdingRow(0));
  }

  @Test
  void addingWhileLoggedOutShowsError() {
    addTransaction("AAPL", "BUY", "1", "150", "2026-11-20");

    assertEquals("Please log in to add transactions.", text("dashboardMessage"));
  }

  // ---- helpers ----

  private void logIn(String username) {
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

  private void addTransaction(
      String ticker, String type, String quantity, String price, String date) {
    onEdt(
        () -> {
          field("dashboardTicker").setText(ticker);
          ((JComboBox<?>) find("dashboardType")).setSelectedItem(type);
          field("dashboardQuantity").setText(quantity);
          field("dashboardPrice").setText(price);
          field("dashboardDate").setText(date);
          ((AbstractButton) find("dashboardAddButton")).doClick();
          return null;
        });
  }

  private void chooseAssetType(String label) {
    onEdt(
        () -> {
          ((JComboBox<?>) find("dashboardAssetType")).setSelectedItem(label);
          return null;
        });
  }

  private String text(String name) {
    return onEdt(() -> ((JLabel) find(name)).getText());
  }

  /** One table row as "cell | cell | ...". */
  private String holdingRow(int index) {
    return onEdt(
        () -> {
          JTable table = (JTable) find("dashboardHoldings");
          StringBuilder row = new StringBuilder();
          for (int column = 0; column < table.getColumnCount(); column++) {
            if (column > 0) {
              row.append(" | ");
            }
            row.append(table.getValueAt(index, column));
          }
          return row.toString();
        });
  }

  private int rowCount() {
    return onEdt(() -> ((JTable) find("dashboardHoldings")).getRowCount());
  }

  /** The allocation legend's labels, joined with three spaces. */
  private String allocation() {
    return onEdt(
        () -> {
          StringBuilder text = new StringBuilder();
          for (Component item : ((Container) find("dashboardAllocation")).getComponents()) {
            if (text.length() > 0) {
              text.append("   ");
            }
            text.append(((JLabel) item).getText());
          }
          return text.toString();
        });
  }

  private JTextField field(String name) {
    return (JTextField) find(name);
  }

  private Component find(String name) {
    Component found = search(view, name);
    assertNotNull(found, "No component named " + name);
    return found;
  }

  private static Component search(Container container, String name) {
    for (Component child : container.getComponents()) {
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

  /** Runs on the Swing thread and waits, so every update has finished before checking. */
  private static <T> T onEdt(Supplier<T> action) {
    AtomicReference<T> result = new AtomicReference<>();
    try {
      SwingUtilities.invokeAndWait(() -> result.set(action.get()));
    } catch (InterruptedException | InvocationTargetException e) {
      throw new IllegalStateException(e);
    }
    return result.get();
  }

  @Test
  void onlyPlainNumbersAreAccepted() {
    assertEquals(1250.5, DashboardView.parseNumber("1,250.5", false));
    assertEquals(0.5, DashboardView.parseNumber(".5", false));
    assertEquals(-5.0, DashboardView.parseNumber("-5", false));
    assertEquals(99.95, DashboardView.parseNumber("$99.95", true));
    assertNull(DashboardView.parseNumber("$99.95", false));
    assertNull(DashboardView.parseNumber("1e9", false));
    assertNull(DashboardView.parseNumber("NaN", false));
    assertNull(DashboardView.parseNumber("Infinity", false));
    assertNull(DashboardView.parseNumber("12,34", false));
    assertNull(DashboardView.parseNumber("", false));
  }

  @Test
  void aMissingTickerIsReportedBeforeTheOtherFields() {
    logIn("ryan");

    addTransaction("", "BUY", "", "", "2026-11-20");

    assertEquals("Please enter a ticker, like AAPL.", text("dashboardMessage"));
  }

  @Test
  void theHistoryListsEveryTrade() {
    logIn("ryan");

    addTransaction("AAPL", "BUY", "10", "150", "2026-11-20");
    addTransaction("AAPL", "SELL", "4", "190", "2026-11-21");

    assertEquals(2, onEdt(() -> ((javax.swing.JTable) find("dashboardHistory")).getRowCount()));
    assertEquals("Sold 4 AAPL.", text("dashboardMessage"));
  }
}
