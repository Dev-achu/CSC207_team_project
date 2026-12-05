package use_case.performance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import data_access.InMemoryInflationDataGateway;
import data_access.InMemoryPortfolioRepository;
import entity.AssetClass;
import entity.Benchmark;
import entity.Portfolio;
import entity.PricePoint;
import entity.Security;
import entity.Transaction;
import entity.TransactionType;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import use_case.PortfolioQuoteCurrency;

/** Edge-case and regression tests for {@link PerformanceInteractor}. */
class PerformanceEdgeCasesTest {
  private static final LocalDate START = LocalDate.of(2025, 1, 1);
  private static final LocalDate MID = LocalDate.of(2025, 6, 1);
  private static final LocalDate END = LocalDate.of(2025, 12, 1);

  @Test
  void handlesSellsInsideDateRangeCorrectly() {
    InMemoryPortfolioRepository repo = new InMemoryPortfolioRepository();
    Security apple = new Security("AAPL", "Apple Inc.", AssetClass.STOCK);
    Portfolio portfolio = new Portfolio("p1", "alice", "My Portfolio");
    portfolio.addTransaction(new Transaction("1", apple, TransactionType.BUY, 10, 100, START));
    // Sell 5 shares mid-year at $150 ($750 proceeds); remaining 5 shares end at $200 ($1,000).
    // Base capital = $1,000; ending wealth = $1,000 + $750 = $1,750 -> +75% return.
    portfolio.addTransaction(new Transaction("2", apple, TransactionType.SELL, 5, 150, MID));
    repo.save(portfolio);

    PerformanceOutputData[] captured = new PerformanceOutputData[1];
    PerformanceInteractor interactor =
        new PerformanceInteractor(
            repo,
            stubMarket(
                List.of(
                    new PricePoint(apple, START, 100),
                    new PricePoint(apple, MID, 150),
                    new PricePoint(apple, END, 200)),
                false),
            cpi(300, 306),
            capturingPresenter(captured, new String[1]));

    interactor.execute(new PerformanceInputData("alice", START, END, "SPY"));

    assertNotNull(captured[0]);
    assertEquals(0.75, captured[0].getPortfolioNominalReturn(), 1e-6);
  }

  @Test
  void handlesOutOfOrderTransactionsChronologically() {
    InMemoryPortfolioRepository repo = new InMemoryPortfolioRepository();
    Security apple = new Security("AAPL", "Apple Inc.", AssetClass.STOCK);
    Portfolio portfolio = new Portfolio("p1", "alice", "My Portfolio");
    // Insertion order: BUY 10 on Mar 1, SELL 5 on Feb 1, backdated BUY 10 on Jan 1.
    // Chronologically by Feb 1: +10 (Jan 1) - 5 (Feb 1) = 5 shares; by Mar 1: 15 shares.
    portfolio.addTransaction(
        new Transaction("1", apple, TransactionType.BUY, 10, 100, LocalDate.of(2025, 3, 1)));
    portfolio.addTransaction(
        new Transaction("2", apple, TransactionType.SELL, 5, 100, LocalDate.of(2025, 2, 1)));
    portfolio.addTransaction(
        new Transaction("3", apple, TransactionType.BUY, 10, 100, START));
    repo.save(portfolio);

    PerformanceOutputData[] captured = new PerformanceOutputData[1];
    PerformanceInteractor interactor =
        new PerformanceInteractor(
            repo,
            stubMarket(
                List.of(
                    new PricePoint(apple, START, 100),
                    new PricePoint(apple, END, 120)),
                false),
            cpi(300, 306),
            capturingPresenter(captured, new String[1]));

    interactor.execute(new PerformanceInputData("alice", START, END, "SPY"));

    // Start value (Jan 1) = 10 * 100 = 1000; buysAfterStart = 1000; sellsAfterStart = 500;
    // End shares = 15 * 120 = 1800 -> endingWealth = 2300, base = 2000 -> +15%.
    assertNotNull(captured[0]);
    assertEquals(0.15, captured[0].getPortfolioNominalReturn(), 1e-6);
  }

  @Test
  void fallbackPriceSelectsLatestOnOrBeforeDateInsteadOfFutureTrade() {
    InMemoryPortfolioRepository repo = new InMemoryPortfolioRepository();
    Security apple = new Security("AAPL", "Apple Inc.", AssetClass.STOCK);
    Portfolio portfolio = new Portfolio("p1", "alice", "My Portfolio");
    // Insert future-dated trade first, then start-dated trade.
    portfolio.addTransaction(new Transaction("1", apple, TransactionType.BUY, 5, 200, END));
    portfolio.addTransaction(new Transaction("2", apple, TransactionType.BUY, 10, 100, START));
    repo.save(portfolio);

    PerformanceOutputData[] captured = new PerformanceOutputData[1];
    // Return empty price history so PerformanceInteractor uses transaction price fallback.
    PerformanceInteractor interactor =
        new PerformanceInteractor(
            repo,
            stubMarket(List.of(), false),
            cpi(300, 306),
            capturingPresenter(captured, new String[1]));

    interactor.execute(new PerformanceInputData("alice", START, END, "SPY"));

    // Start value = 10 * 100 = 1000 (NOT 10 * 200!), buysAfterStart = 5 * 200 = 1000,
    // End value = 15 * 200 = 3000 -> return = (3000 - 2000) / 2000 = +50%.
    assertNotNull(captured[0]);
    assertEquals(0.50, captured[0].getPortfolioNominalReturn(), 1e-6);
  }

  @Test
  void closedHistoricalForeignPositionBeforeRangeDoesNotTriggerMixedMarkets() {
    InMemoryPortfolioRepository repo = new InMemoryPortfolioRepository();
    Security xiu = new Security("XIU.TO", "TSX", AssetClass.STOCK);
    Security apple = new Security("AAPL", "Apple", AssetClass.STOCK);
    Portfolio portfolio = new Portfolio("p1", "alice", "My Portfolio");
    // Bought and completely sold XIU.TO in 2024, before START (2025-01-01).
    portfolio.addTransaction(
        new Transaction("1", xiu, TransactionType.BUY, 10, 30, LocalDate.of(2024, 1, 1)));
    portfolio.addTransaction(
        new Transaction("2", xiu, TransactionType.SELL, 10, 35, LocalDate.of(2024, 6, 1)));
    portfolio.addTransaction(new Transaction("3", apple, TransactionType.BUY, 10, 100, START));
    repo.save(portfolio);

    PerformanceOutputData[] captured = new PerformanceOutputData[1];
    String[] error = new String[1];
    PerformanceInteractor interactor =
        new PerformanceInteractor(
            repo,
            stubMarket(
                List.of(new PricePoint(apple, START, 100), new PricePoint(apple, END, 120)),
                false),
            cpi(300, 306),
            capturingPresenter(captured, error));

    interactor.execute(new PerformanceInputData("alice", START, END, "SPY"));

    assertNull(error[0]);
    assertNotNull(captured[0]);
    assertEquals(0.20, captured[0].getPortfolioNominalReturn(), 1e-6);
  }

  @Test
  void rejectsActiveMixedMarketPortfolio() {
    InMemoryPortfolioRepository repo = new InMemoryPortfolioRepository();
    Security xiu = new Security("XIU.TO", "TSX", AssetClass.STOCK);
    Security apple = new Security("AAPL", "Apple", AssetClass.STOCK);
    Portfolio portfolio = new Portfolio("p1", "alice", "Mixed");
    portfolio.addTransaction(new Transaction("1", xiu, TransactionType.BUY, 10, 35, START));
    portfolio.addTransaction(new Transaction("2", apple, TransactionType.BUY, 10, 100, START));
    repo.save(portfolio);

    String[] error = new String[1];
    PerformanceInteractor interactor =
        new PerformanceInteractor(
            repo, stubMarket(List.of(), false), cpi(300, 306), capturingPresenter(new PerformanceOutputData[1], error));

    interactor.execute(new PerformanceInputData("alice", START, END, "SPY"));

    assertEquals(PortfolioQuoteCurrency.MIXED_MARKETS, error[0]);
  }

  @Test
  void coverageCheckRejectsLargeGapAndIncompleteBenchmarkOrHoldingRange() {
    InMemoryPortfolioRepository repo = new InMemoryPortfolioRepository();
    Security apple = new Security("AAPL", "Apple", AssetClass.STOCK);
    LocalDate start = LocalDate.of(2025, 1, 1);
    LocalDate end = LocalDate.of(2025, 2, 1);
    Portfolio portfolio = new Portfolio("p1", "alice", "My Portfolio");
    portfolio.addTransaction(new Transaction("1", apple, TransactionType.BUY, 10, 100, start));
    repo.save(portfolio);

    // Dense weekly benchmark, but AAPL has a 20-day gap (> 10 days).
    List<PricePoint> weeklyBenchmark = weeklyPoints(start, end, 500, 520);
    List<PricePoint> gappedApple =
        List.of(
            new PricePoint(apple, start, 100),
            new PricePoint(apple, LocalDate.of(2025, 1, 25), 110),
            new PricePoint(apple, end, 115));

    PerformanceStockDataAccessInterface market =
        new PerformanceStockDataAccessInterface() {
          @Override
          public List<PricePoint> getPriceHistory(
              String ticker, LocalDate startDate, LocalDate endDate) {
            return gappedApple;
          }

          @Override
          public Benchmark getBenchmarkSeries(
              String benchmarkSymbol, LocalDate startDate, LocalDate endDate) {
            return new Benchmark("S&P 500", "SPY", weeklyBenchmark);
          }

          @Override
          public boolean requiresCoverageCheck() {
            return true;
          }
        };

    String[] error = new String[1];
    PerformanceInteractor interactor =
        new PerformanceInteractor(
            repo, market, cpi(300, 303), capturingPresenter(new PerformanceOutputData[1], error));

    interactor.execute(new PerformanceInputData("alice", start, end, "SPY"));

    assertNotNull(error[0]);
    assertTrue(error[0].contains("AAPL"));
    assertTrue(error[0].contains("does not cover"));

    // Benchmark only starts 15 days late -> rejected for benchmark coverage.
    PerformanceStockDataAccessInterface lateBenchmark =
        new PerformanceStockDataAccessInterface() {
          @Override
          public List<PricePoint> getPriceHistory(
              String ticker, LocalDate startDate, LocalDate endDate) {
            return weeklyPoints(start, end, 100, 110);
          }

          @Override
          public Benchmark getBenchmarkSeries(
              String benchmarkSymbol, LocalDate startDate, LocalDate endDate) {
            return new Benchmark("S&P 500", "SPY", weeklyPoints(start.plusDays(15), end, 500, 510));
          }

          @Override
          public boolean requiresCoverageCheck() {
            return true;
          }
        };
    String[] bmError = new String[1];
    new PerformanceInteractor(
            repo,
            lateBenchmark,
            cpi(300, 303),
            capturingPresenter(new PerformanceOutputData[1], bmError))
        .execute(new PerformanceInputData("alice", start, end, "SPY"));
    assertNotNull(bmError[0]);
    assertTrue(bmError[0].contains("benchmark period"));
  }

  @Test
  void rejectsNullEndDateAndNullBenchmarkAndHandlesNegativeReturns() {
    InMemoryPortfolioRepository repo = new InMemoryPortfolioRepository();
    Security apple = new Security("AAPL", "Apple", AssetClass.STOCK);
    Portfolio portfolio = new Portfolio("p1", "alice", "My Portfolio");
    portfolio.addTransaction(new Transaction("1", apple, TransactionType.BUY, 10, 100, START));
    repo.save(portfolio);

    String[] error = new String[1];
    PerformanceOutputData[] captured = new PerformanceOutputData[1];
    PerformanceInteractor interactor =
        new PerformanceInteractor(
            repo,
            stubMarket(
                List.of(new PricePoint(apple, START, 100), new PricePoint(apple, END, 80)),
                false),
            cpi(300, 306),
            capturingPresenter(captured, error));

    interactor.execute(new PerformanceInputData("alice", START, null, "SPY"));
    assertEquals("Start date and end date are required.", error[0]);

    interactor.execute(new PerformanceInputData("alice", START, END, null));
    assertEquals("Please select a benchmark.", error[0]);

    interactor.execute(new PerformanceInputData("alice", START, END, "SPY"));
    assertNotNull(captured[0]);
    assertEquals(-0.20, captured[0].getPortfolioNominalReturn(), 1e-6);
    assertFalse(captured[0].isBeatingBenchmark());
    assertFalse(captured[0].isBeatingInflation());
  }

  private static List<PricePoint> weeklyPoints(
      LocalDate start, LocalDate end, double startPrice, double endPrice) {
    List<PricePoint> points = new ArrayList<>();
    LocalDate day = start;
    while (day.isBefore(end)) {
      points.add(new PricePoint(day, startPrice));
      day = day.plusDays(7);
    }
    points.add(new PricePoint(end, endPrice));
    return points;
  }

  private static PerformanceStockDataAccessInterface stubMarket(
      List<PricePoint> applePrices, boolean requireCoverage) {
    return new PerformanceStockDataAccessInterface() {
      @Override
      public List<PricePoint> getPriceHistory(
          String ticker, LocalDate startDate, LocalDate endDate) {
        return applePrices;
      }

      @Override
      public Benchmark getBenchmarkSeries(
          String benchmarkSymbol, LocalDate startDate, LocalDate endDate) {
        return new Benchmark(
            "S&P 500",
            "SPY",
            List.of(new PricePoint(startDate, 500), new PricePoint(endDate, 550)));
      }

      @Override
      public boolean requiresCoverageCheck() {
        return requireCoverage;
      }
    };
  }

  private static InMemoryInflationDataGateway cpi(double startVal, double endVal) {
    InMemoryInflationDataGateway gateway = new InMemoryInflationDataGateway();
    gateway.addCpiPoint(START, startVal);
    gateway.addCpiPoint(END, endVal);
    gateway.addCpiPoint(LocalDate.of(2025, 2, 1), endVal);
    return gateway;
  }

  private static PerformanceOutputBoundary capturingPresenter(
      PerformanceOutputData[] output, String[] error) {
    return new PerformanceOutputBoundary() {
      @Override
      public void prepareSuccessView(PerformanceOutputData outputData) {
        output[0] = outputData;
      }

      @Override
      public void prepareFailView(String errorMessage) {
        error[0] = errorMessage;
      }
    };
  }
}
