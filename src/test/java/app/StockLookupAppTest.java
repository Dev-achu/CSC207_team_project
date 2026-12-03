package app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import data_access.InMemoryPortfolioRepository;
import entity.AssetClass;
import entity.PricePoint;
import entity.Security;
import entity.StockMetrics;
import entity.StockSnapshot;
import interface_adapter.account.LoggedInState;
import interface_adapter.account.LoggedInViewModel;
import java.awt.Component;
import java.awt.Container;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import use_case.dashboard.DashboardStockDataAccessInterface;
import use_case.stock_lookup.StockDataException;
import use_case.stock_lookup.StockLookupDataAccessInterface;
import view.StockLookupView;

/** Checks stock lookup display and purchase controls with stubbed market data. */
class StockLookupAppTest {
  /** Checks lookup results, purchase availability after logout, and failed searches. */
  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void screenDisplaysLookupResultAndClearsItAfterFailedSearch(boolean unexpectedFailure)
      throws Exception {
    LocalDate date = LocalDate.of(2026, 1, 5);
    Security apple = new Security("AAPL", "Apple Inc.", AssetClass.STOCK);
    PricePoint quote = new PricePoint(apple, date, 190);
    StockSnapshot snapshot =
        new StockSnapshot(quote, List.of(quote), new StockMetrics(20.0, null, 220.0));
    AtomicReference<String> submittedTicker = new AtomicReference<>();
    StockLookupDataAccessInterface lookupData =
        ticker -> {
          submittedTicker.set(ticker);
          if (ticker.equals("UNKNOWN")) {
            if (unexpectedFailure) {
              throw new IllegalStateException("Unexpected provider failure");
            }
            throw new StockDataException("Ticker not found: UNKNOWN.");
          }
          return new StockLookupDataAccessInterface.Result(snapshot, "");
        };
    DashboardStockDataAccessInterface dashboardData =
        new DashboardStockDataAccessInterface() {
          @Override
          public Security findSecurity(String ticker) {
            return apple;
          }

          @Override
          public double getCurrentPrice(String ticker) {
            return quote.getClose();
          }
        };

    CountDownLatch rendered = new CountDownLatch(1);
    AtomicReference<StockLookupView> view = new AtomicReference<>();
    LoggedInViewModel session = new LoggedInViewModel();
    SwingUtilities.invokeAndWait(
        () -> {
          session.getState().setUsername("diego");
          view.set(
              StockLookupApp.createView(
                  lookupData, dashboardData, new InMemoryPortfolioRepository(), session));
          JButton add =
              find(
                  view.get(), JButton.class, button -> button.getText().equals("Add to portfolio"));
          assertFalse(add.isEnabled());
          add.addPropertyChangeListener(
              "enabled",
              event -> {
                if (Boolean.TRUE.equals(event.getNewValue())) {
                  rendered.countDown();
                }
              });

          find(view.get(), JTextField.class, field -> true).setText(" aapl ");
          find(view.get(), JButton.class, button -> button.getText().equals("Look up")).doClick();
        });

    assertTrue(rendered.await(5, TimeUnit.SECONDS));
    assertEquals("AAPL", submittedTicker.get());
    SwingUtilities.invokeAndWait(
        () -> {
          session.setState(new LoggedInState());
          session.firePropertyChanged();
        });
    SwingUtilities.invokeAndWait(
        () ->
            assertFalse(
                find(
                        view.get(),
                        JButton.class,
                        button -> button.getText().equals("Add to portfolio"))
                    .isEnabled()));
    CountDownLatch failureRendered = new CountDownLatch(1);
    SwingUtilities.invokeAndWait(
        () -> {
          JLabel latest =
              find(view.get(), JLabel.class, label -> label.getText().startsWith("Latest close:"));
          JLabel metrics =
              find(view.get(), JLabel.class, label -> label.getText().startsWith("P/E:"));
          assertEquals("Latest close: 190.00 (2026-01-05)", latest.getText());
          assertTrue(metrics.getText().contains("52-week low: Unavailable"));

          JButton search =
              find(view.get(), JButton.class, button -> button.getText().equals("Look up"));
          search.addPropertyChangeListener(
              "enabled",
              event -> {
                if (Boolean.TRUE.equals(event.getNewValue())) {
                  failureRendered.countDown();
                }
              });
          find(view.get(), JTextField.class, field -> true).setText("unknown");
          search.doClick();
        });

    assertTrue(failureRendered.await(5, TimeUnit.SECONDS));
    assertEquals("UNKNOWN", submittedTicker.get());
    SwingUtilities.invokeAndWait(
        () -> {
          JLabel error =
              find(view.get(), JLabel.class, label -> "lookupStatus".equals(label.getName()));
          assertEquals(
              unexpectedFailure
                  ? "The operation could not be completed."
                  : "Ticker not found: UNKNOWN.",
              error.getText());
          assertFalse(
              find(view.get(), JButton.class, button -> button.getText().equals("Add to portfolio"))
                  .isEnabled());
          assertNull(
              findOrNull(
                  view.get(), JLabel.class, label -> label.getText().startsWith("Latest close:")));
        });
  }

  private <T extends Component> T find(Container parent, Class<T> type, Predicate<T> matches) {
    return Objects.requireNonNull(
        findOrNull(parent, type, matches),
        "The lookup view is missing a matching " + type.getSimpleName());
  }

  /** Holds a buy in progress while switching accounts, then checks ownership and UI isolation. */
  @Test
  void purchaseFinishingAfterLogoutStaysWithItsOriginalOwner() throws Exception {
    Security apple = new Security("AAPL", "Apple Inc.", AssetClass.STOCK);
    PricePoint quote = new PricePoint(apple, LocalDate.of(2026, 1, 5), 190);
    StockSnapshot snapshot =
        new StockSnapshot(quote, List.of(quote), new StockMetrics(null, null, null));
    CountDownLatch purchaseStarted = new CountDownLatch(1);
    CountDownLatch releasePurchase = new CountDownLatch(1);
    CountDownLatch lookupFinished = new CountDownLatch(1);
    CountDownLatch purchaseFinished = new CountDownLatch(1);
    InMemoryPortfolioRepository portfolios = new InMemoryPortfolioRepository();
    LoggedInViewModel session = new LoggedInViewModel();
    DashboardStockDataAccessInterface dashboard =
        new DashboardStockDataAccessInterface() {
          @Override
          public Security findSecurity(String ticker) {
            purchaseStarted.countDown();
            try {
              if (!releasePurchase.await(5, TimeUnit.SECONDS)) {
                throw new AssertionError("Purchase was not released.");
              }
            } catch (InterruptedException failure) {
              Thread.currentThread().interrupt();
              throw new AssertionError(failure);
            }
            return apple;
          }

          @Override
          public double getCurrentPrice(String ticker) {
            return quote.getClose();
          }
        };
    AtomicReference<StockLookupView> screen = new AtomicReference<>();
    SwingUtilities.invokeAndWait(
        () -> {
          session.getState().setUsername("alice");
          StockLookupView view =
              StockLookupApp.createView(
                  ticker -> new StockLookupDataAccessInterface.Result(snapshot, ""),
                  dashboard,
                  portfolios,
                  session);
          screen.set(view);
          JButton add =
              find(view, JButton.class, button -> "lookupAddButton".equals(button.getName()));
          add.addPropertyChangeListener(
              "enabled",
              event -> {
                if (Boolean.TRUE.equals(event.getNewValue())) {
                  lookupFinished.countDown();
                }
              });
          find(view, JTextField.class, field -> "lookupTicker".equals(field.getName()))
              .setText("AAPL");
          find(view, JButton.class, button -> "lookupSearchButton".equals(button.getName()))
              .doClick();
        });
    assertTrue(lookupFinished.await(5, TimeUnit.SECONDS));
    try {
      SwingUtilities.invokeAndWait(
          () -> {
            StockLookupView view = screen.get();
            find(view, JButton.class, button -> "lookupAddButton".equals(button.getName()))
                .doClick();
            find(view, JButton.class, button -> "lookupRecordPurchase".equals(button.getName()))
                .doClick();
          });
      assertTrue(purchaseStarted.await(5, TimeUnit.SECONDS));
      SwingUtilities.invokeAndWait(
          () -> {
            JButton search =
                find(
                    screen.get(),
                    JButton.class,
                    button -> "lookupSearchButton".equals(button.getName()));
            assertFalse(search.isEnabled());
            search.addPropertyChangeListener(
                "enabled",
                event -> {
                  if (Boolean.TRUE.equals(event.getNewValue())) {
                    purchaseFinished.countDown();
                  }
                });
            session.setState(new LoggedInState());
            session.firePropertyChanged();
            LoggedInState bob = new LoggedInState();
            bob.setUsername("bob");
            session.setState(bob);
            session.firePropertyChanged();
          });
    } finally {
      releasePurchase.countDown();
    }
    assertTrue(purchaseFinished.await(5, TimeUnit.SECONDS));
    assertEquals(1, portfolios.findByOwner("alice").getTransactions().size());
    assertNull(portfolios.findByOwner("bob"));
    SwingUtilities.invokeAndWait(
        () -> {
          assertEquals(
              " ",
              find(
                      screen.get(),
                      JLabel.class,
                      label -> "lookupPortfolioStatus".equals(label.getName()))
                  .getText());
          assertEquals(
              "",
              find(screen.get(), JTextArea.class, area -> "lookupHoldings".equals(area.getName()))
                  .getText());
        });
  }

  private <T extends Component> T findOrNull(
      Container parent, Class<T> type, Predicate<T> matches) {
    for (Component child : parent.getComponents()) {
      if (type.isInstance(child) && matches.test(type.cast(child))) {
        return type.cast(child);
      }
      if (child instanceof Container) {
        T result = findOrNull((Container) child, type, matches);
        if (result != null) {
          return result;
        }
      }
    }
    return null;
  }
}
