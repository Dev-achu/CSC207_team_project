package view.performance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.PerformanceApp;
import data_access.DemoInflationDataGateway;
import data_access.DemoStockDataAccess;
import data_access.InMemoryPortfolioRepository;
import interface_adapter.account.LoggedInState;
import interface_adapter.account.LoggedInViewModel;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import javax.swing.AbstractButton;
import javax.swing.JLabel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import use_case.PortfolioRepository;

/** Unit tests for {@link ReturnChart} and edge cases in {@link PerformanceView}. */
class ReturnChartAndPerformanceEdgeTest {

  @Test
  void returnChartHandlesEmptyTwoPointsSmallRangesNegativeValuesAndNaN() throws Exception {
    onEdt(
        () -> {
          ReturnChart chart = new ReturnChart();
          chart.setSize(640, 260);

          // Empty state
          chart.clear();
          assertEquals("No chart data.", chart.getAccessibleContext().getAccessibleDescription());
          paintToImage(chart);

          // Exactly 2 points with tiny range (exercises step < 0.1 and 2-point label dedup)
          chart.setData(
              List.of("2026-01-01", "2026-01-02"),
              List.of(0.0, 0.04),
              List.of(0.0, -0.02),
              List.of(0.0, 0.01));
          assertTrue(
              chart
                  .getAccessibleContext()
                  .getAccessibleDescription()
                  .contains("2026-01-01 to 2026-01-02"));
          paintToImage(chart);

          // Multi-point with negative values and NaN guard
          chart.setData(
              List.of("2025-01-01", "2025-06-01", "2025-12-01"),
              List.of(0.0, -15.5, 22.3),
              List.of(0.0, 5.0, Double.NaN),
              List.of(0.0, 1.5, 3.0));
          paintToImage(chart);
          return null;
        });
  }

  @Test
  void performanceViewValidatesLoggedOutInvalidEndDateAndBackgroundFailure() throws Exception {
    LocalDate today = LocalDate.of(2026, 11, 20);
    DemoStockDataAccess demo = new DemoStockDataAccess(today);
    InMemoryPortfolioRepository repo = new InMemoryPortfolioRepository();
    repo.save(PerformanceApp.demoPortfolio(demo, today));
    LoggedInViewModel session = new LoggedInViewModel();

    PerformanceView view =
        onEdt(
            () ->
                PerformanceApp.createView(
                    repo, demo, new DemoInflationDataGateway(today), session));

    // Clicking Compare while logged out shows a clear message.
    onEdt(
        () -> {
          ((AbstractButton) find(view, "performanceCompareButton")).doClick();
          return null;
        });
    assertEquals(
        "Please log in to compare your performance.", labelText(view, "performanceMessage"));

    // Log in and test invalid end date format.
    onEdt(
        () -> {
          LoggedInState state = new LoggedInState();
          state.setUsername("demo");
          session.setState(state);
          session.firePropertyChanged();
          ((JTextField) find(view, "performanceStart")).setText("2025-11-20");
          ((JTextField) find(view, "performanceEnd")).setText("not-a-date");
          ((AbstractButton) find(view, "performanceCompareButton")).doClick();
          return null;
        });
    assertTrue(labelText(view, "performanceMessage").contains("Dates must look like"));

    // Background worker exception displays the failure callback error message.
    PortfolioRepository crashingRepo =
        new PortfolioRepository() {
          @Override
          public entity.Portfolio findByOwner(String username) {
            throw new RuntimeException("Unexpected crash");
          }

          @Override
          public void save(entity.Portfolio portfolio) {}
        };
    PerformanceView bgView =
        onEdt(
            () -> {
              PerformanceView v =
                  PerformanceApp.createView(
                      crashingRepo, demo, new DemoInflationDataGateway(today), session);
              v.enableBackgroundMarketData();
              return v;
            });

    CountDownLatch failed = new CountDownLatch(1);
    onEdt(
        () -> {
          JLabel msg = (JLabel) find(bgView, "performanceMessage");
          msg.addPropertyChangeListener(
              "text",
              evt -> {
                if ("Unable to compare portfolio performance.".equals(evt.getNewValue())) {
                  failed.countDown();
                }
              });
          ((AbstractButton) find(bgView, "performanceCompareButton")).doClick();
          return null;
        });
    assertTrue(failed.await(5, TimeUnit.SECONDS));
  }

  private static void paintToImage(Component component) {
    BufferedImage image = new BufferedImage(640, 260, BufferedImage.TYPE_INT_ARGB);
    Graphics2D g2 = image.createGraphics();
    try {
      component.paint(g2);
    } finally {
      g2.dispose();
    }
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
