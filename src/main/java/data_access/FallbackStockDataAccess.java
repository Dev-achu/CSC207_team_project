package data_access;

import entity.Benchmark;
import entity.PricePoint;
import entity.Security;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import use_case.InflationDataGateway;
import use_case.dashboard.DashboardStockDataAccessInterface;
import use_case.dashboard.PriceUnavailableException;
import use_case.performance.PerformanceStockDataAccessInterface;
import use_case.rebalance.RebalanceStockDataAccessInterface;
import use_case.stock_lookup.StockDataException;
import use_case.stock_lookup.StockLookupDataAccessInterface;

/**
 * Combines live Alpha Vantage market data and SQLite CPI observations with the built-in demo market
 * and CPI sources as a fallback when no API key is set, when the daily request quota is exhausted,
 * or when offline.
 */
public final class FallbackStockDataAccess
    implements StockLookupDataAccessInterface,
        DashboardStockDataAccessInterface,
        RebalanceStockDataAccessInterface,
        PerformanceStockDataAccessInterface,
        InflationDataGateway {
  private final AlphaVantageStockDataAccess primary;
  private final DemoStockDataAccess fallback;
  private final InflationDataGateway primaryInflation;
  private final InflationDataGateway fallbackInflation;

  /**
   * Creates a data access gateway backed by Alpha Vantage, SQLite CPI data, and the built-in demo
   * fallback sources.
   *
   * @param primary the live Alpha Vantage market data client
   * @param primaryInflation the primary CPI source (e.g. {@link DatabaseInflationDataGateway})
   */
  public FallbackStockDataAccess(
      AlphaVantageStockDataAccess primary, InflationDataGateway primaryInflation) {
    this(primary, new DemoStockDataAccess(), primaryInflation, new DemoInflationDataGateway());
  }

  /**
   * Creates a data access gateway with explicit primary and fallback sources.
   *
   * @param primary the live Alpha Vantage market data client
   * @param fallback the built-in demo stock data source
   * @param primaryInflation the primary CPI source
   * @param fallbackInflation the fallback CPI source
   */
  public FallbackStockDataAccess(
      AlphaVantageStockDataAccess primary,
      DemoStockDataAccess fallback,
      InflationDataGateway primaryInflation,
      InflationDataGateway fallbackInflation) {
    this.primary = primary;
    this.fallback = fallback;
    this.primaryInflation = primaryInflation;
    this.fallbackInflation = fallbackInflation;
  }

  /**
   * Tries demo data on provider failure and preserves the original error if demo data is
   * unavailable.
   */
  @Override
  public Result lookup(String ticker) throws StockDataException {
    try {
      return primary.lookup(ticker);
    } catch (StockDataException failure) {
      if (fallback == null
          || Thread.currentThread().isInterrupted()
          || (failure.getMessage() != null
              && failure.getMessage().startsWith("Ticker not found:"))) {
        throw failure;
      }
      try {
        return fallback.lookup(ticker);
      } catch (StockDataException demoUnavailable) {
        throw failure;
      }
    }
  }

  /**
   * Tries the primary source first. If it cannot answer, demo data is used when it knows the
   * ticker; otherwise the primary source's reason (such as a reached API limit) is kept.
   */
  @Override
  public Security findSecurity(String ticker) throws PriceUnavailableException {
    String normalized = ticker == null ? "" : ticker.strip().toUpperCase(Locale.ROOT);
    Security found;
    try {
      found = primary.findSecurity(normalized);
    } catch (PriceUnavailableException failure) {
      Security demo = fallback == null ? null : fallback.findSecurity(normalized);
      if (demo != null) {
        return demo;
      }
      throw failure;
    }
    if (found != null) {
      return found;
    }
    return fallback == null ? null : fallback.findSecurity(normalized);
  }

  @Override
  public double getCurrentPrice(String ticker) throws PriceUnavailableException {
    return getMarketPrice(ticker).close;
  }

  @Override
  public Price getMarketPrice(String ticker) throws PriceUnavailableException {
    String normalized = ticker == null ? "" : ticker.strip().toUpperCase(Locale.ROOT);
    try {
      return primary.getMarketPrice(normalized);
    } catch (PriceUnavailableException failure) {
      if (fallback == null || Thread.currentThread().isInterrupted()) {
        throw failure;
      }
      return fallback.getMarketPrice(normalized);
    }
  }

  @Override
  public List<PricePoint> getPriceHistory(String ticker, LocalDate startDate, LocalDate endDate) {
    List<PricePoint> history = primary.getPriceHistory(ticker, startDate, endDate);
    if (fallback == null || !history.isEmpty()) {
      return history;
    }
    return fallback.getPriceHistory(ticker, startDate, endDate);
  }

  @Override
  public boolean requiresCoverageCheck() {
    return fallback == null && primary.requiresCoverageCheck();
  }

  @Override
  public Benchmark getBenchmarkSeries(
      String benchmarkSymbol, LocalDate startDate, LocalDate endDate) {
    Benchmark benchmark = primary.getBenchmarkSeries(benchmarkSymbol, startDate, endDate);
    if (benchmark != null && benchmark.hasDataInRange(startDate, endDate)) {
      return benchmark;
    }
    return fallback == null
        ? null
        : fallback.getBenchmarkSeries(benchmarkSymbol, startDate, endDate);
  }

  @Override
  public Benchmark getCpiSeries(LocalDate startDate, LocalDate endDate) {
    if (primaryInflation != null) {
      Benchmark cpi = primaryInflation.getCpiSeries(startDate, endDate);
      if (cpi != null && cpi.hasDataInRange(startDate, endDate)) {
        return cpi;
      }
    }
    Benchmark apiCpi = primary.getCpiSeries(startDate, endDate);
    if (apiCpi != null && apiCpi.hasDataInRange(startDate, endDate)) {
      return apiCpi;
    }
    return fallbackInflation == null ? null : fallbackInflation.getCpiSeries(startDate, endDate);
  }
}
