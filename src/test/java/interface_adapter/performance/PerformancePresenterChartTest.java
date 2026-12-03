package interface_adapter.performance;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import use_case.performance.ComparisonPoint;
import use_case.performance.PerformanceOutputData;

/** Checks the numbers the presenter adds for drawing the performance chart. */
class PerformancePresenterChartTest {
  private static final double DELTA = 1e-9;

  @Test
  void chartSeriesAreGivenInPercent() {
    PerformanceViewModel viewModel = new PerformanceViewModel();
    PerformancePresenter presenter = new PerformancePresenter(viewModel);
    List<ComparisonPoint> series =
        List.of(
            new ComparisonPoint(LocalDate.of(2026, 1, 1), 0.0, 0.0, 0.0),
            new ComparisonPoint(LocalDate.of(2026, 6, 1), 0.125, 0.05, 0.012));

    presenter.prepareSuccessView(
        new PerformanceOutputData(
            "My Portfolio",
            "S&P 500",
            LocalDate.of(2026, 1, 1),
            LocalDate.of(2026, 6, 1),
            0.125,
            0.11,
            0.05,
            0.038,
            0.012,
            true,
            true,
            series));

    PerformanceState state = viewModel.getState();
    assertEquals(List.of("2026-01-01", "2026-06-01"), state.getChartDates());
    assertEquals(12.5, state.getPortfolioSeries().get(1), DELTA);
    assertEquals(5.0, state.getBenchmarkSeries().get(1), DELTA);
    assertEquals(1.2, state.getInflationSeries().get(1), DELTA);
    // The existing text rows are still produced, one per point.
    assertEquals(2, state.getChartRows().size());
  }
}
