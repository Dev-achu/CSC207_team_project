package data_access;

import entity.AssetClass;
import entity.Benchmark;
import entity.PricePoint;
import entity.Security;
import entity.StockMetrics;
import entity.StockSnapshot;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import use_case.dashboard.DashboardStockDataAccessInterface;
import use_case.dashboard.PriceUnavailableException;
import use_case.performance.PerformanceStockDataAccessInterface;
import use_case.rebalance.RebalanceStockDataAccessInterface;
import use_case.stock_lookup.StockDataException;
import use_case.stock_lookup.StockLookupDataAccessInterface;

/**
 * A fixed set of securities with made-up prices and made-up price history, for running the app
 * during development and demos without using any Alpha Vantage requests. None of this is real
 * market data.
 *
 * <p>Each security's history follows a steady yearly trend plus a gentle wave, ending at today's
 * demo price. The same date always gives the same price, so results are repeatable.
 *
 * <p>Because the use cases depend on interfaces, this class can be swapped with a real data source
 * in the app's wiring without changing any interactor.
 */
public class DemoStockDataAccess
    implements StockLookupDataAccessInterface,
        DashboardStockDataAccessInterface,
        RebalanceStockDataAccessInterface,
        PerformanceStockDataAccessInterface {
  private static final int DAYS_BETWEEN_POINTS = 7;

  private final Map<String, Security> securities = new HashMap<>();
  private final Map<String, Double> prices = new HashMap<>();
  private final Map<String, double[]> trends = new HashMap<>();
  private final Map<String, Double> peRatios = new HashMap<>();
  private final Map<String, String> benchmarkNames = new HashMap<>();
  private final LocalDate today;

  /** Creates the demo data source, with today's date as the last day of history. */
  public DemoStockDataAccess() {
    this(LocalDate.now());
  }

  /**
   * Creates the demo data source with a fixed "today", so tests get the same history every time
   * they run.
   *
   * @param today the date whose price equals the current demo price
   */
  public DemoStockDataAccess(LocalDate today) {
    this.today = today;
    // ticker, name, asset class, today's price, yearly growth, wave size, wave offset
    add("AAPL", "Apple Inc.", AssetClass.STOCK, 190.00, 0.18, 0.05, 0.0);
    add("MSFT", "Microsoft Corp.", AssetClass.STOCK, 420.00, 0.15, 0.04, 1.1);
    add("GOOGL", "Alphabet Inc.", AssetClass.STOCK, 170.00, 0.12, 0.05, 2.3);
    add("SPY", "SPDR S&P 500 ETF", AssetClass.STOCK, 600.00, 0.11, 0.03, 0.6);
    add("BND", "Vanguard Total Bond Market ETF", AssetClass.BOND, 72.00, 0.03, 0.01, 3.4);
    add("TLT", "iShares 20+ Year Treasury Bond ETF", AssetClass.BOND, 92.00, -0.02, 0.02, 4.0);
    add("GLD", "SPDR Gold Shares", AssetClass.COMMODITY, 240.00, 0.20, 0.03, 1.7);
    add("CASH", "Cash Reserve", AssetClass.CASH, 1.00, 0.00, 0.00, 0.0);
    add("BIL", "SPDR Bloomberg 1-3 Month T-Bill ETF", AssetClass.CASH, 91.50, 0.04, 0.002, 0.5);
    // A Canadian index fund, used as a benchmark and lookup ticker.
    add("XIU", "iShares S&P/TSX 60 Index ETF", AssetClass.STOCK, 38.00, 0.08, 0.025, 2.8);

    peRatios.put("AAPL", 28.5);
    peRatios.put("MSFT", 34.2);
    peRatios.put("GOOGL", 23.8);
    peRatios.put("SPY", 25.4);
    peRatios.put("XIU", 17.6);

    benchmarkNames.put("SPY", "S&P 500");
    benchmarkNames.put("XIU", "S&P/TSX 60");
  }

  private void add(
      String ticker,
      String name,
      AssetClass assetClass,
      double price,
      double yearlyGrowth,
      double wave,
      double waveOffset) {
    securities.put(ticker, new Security(ticker, name, assetClass));
    prices.put(ticker, price);
    trends.put(ticker, new double[] {price, yearlyGrowth, wave, waveOffset});
  }

  @Override
  public Result lookup(String ticker) throws StockDataException {
    String normalized = normalizeTicker(ticker);
    Security security = securities.get(normalized);
    Double currentPrice = prices.get(normalized);
    if (security == null || currentPrice == null) {
      throw new StockDataException("Ticker not found: " + normalized + ".");
    }
    PricePoint quote = new PricePoint(security, today, currentPrice);
    List<PricePoint> history = getPriceHistory(normalized, today.minusDays(140), today);
    List<PricePoint> yearHistory = getPriceHistory(normalized, today.minusYears(1), today);
    double low = currentPrice;
    double high = currentPrice;
    for (PricePoint point : yearHistory) {
      low = Math.min(low, point.getClose());
      high = Math.max(high, point.getClose());
    }
    String fundamentalsWarning =
        peRatios.containsKey(normalized) ? "" : "Fundamentals are unavailable.";
    StockMetrics metrics = new StockMetrics(peRatios.get(normalized), low, high);
    return new Result(new StockSnapshot(quote, history, metrics), "", fundamentalsWarning, true);
  }

  @Override
  public Security findSecurity(String ticker) {
    return securities.get(normalizeTicker(ticker));
  }

  @Override
  public double getCurrentPrice(String ticker) throws PriceUnavailableException {
    String normalized = normalizeTicker(ticker);
    Double price = prices.get(normalized);
    if (price == null) {
      throw new PriceUnavailableException("No demo price for " + ticker + ".");
    }
    return price;
  }

  @Override
  public List<PricePoint> getPriceHistory(String ticker, LocalDate startDate, LocalDate endDate) {
    List<PricePoint> history = new ArrayList<>();
    String normalized = normalizeTicker(ticker);
    Security security = securities.get(normalized);
    if (security == null || startDate == null || endDate == null || startDate.isAfter(endDate)) {
      return history;
    }
    for (LocalDate date : pointDates(startDate, endDate)) {
      history.add(new PricePoint(security, date, priceOn(normalized, date)));
    }
    return history;
  }

  @Override
  public Benchmark getBenchmarkSeries(
      String benchmarkSymbol, LocalDate startDate, LocalDate endDate) {
    if (startDate == null || endDate == null || startDate.isAfter(endDate)) {
      return null;
    }
    String normalized = normalizeBenchmark(benchmarkSymbol);
    String name = benchmarkNames.get(normalized);
    if (name == null) {
      return null;
    }
    List<PricePoint> series = new ArrayList<>();
    for (LocalDate date : pointDates(startDate, endDate)) {
      series.add(new PricePoint(date, priceOn(normalized, date)));
    }
    return new Benchmark(name, normalized, series);
  }

  /**
   * Returns the made-up price of a ticker on a date.
   *
   * @param ticker a demo ticker or benchmark symbol
   * @param date any date
   * @return the demo price on that date
   */
  public double priceOn(String ticker, LocalDate date) {
    String normalized = normalizeTicker(ticker);
    double[] trend = trends.get(normalized);
    if (trend == null) {
      throw new IllegalArgumentException("No demo data for " + ticker + ".");
    }
    double years = ChronoUnit.DAYS.between(today, date) / 365.0;
    // The wave is shifted per ticker, and equals 1 today so today's price is exact.
    double angle = years * 2 * Math.PI * 1.5;
    double wave = (1 + trend[2] * Math.sin(angle + trend[3])) / (1 + trend[2] * Math.sin(trend[3]));
    double price = trend[0] * Math.pow(1 + trend[1], years) * wave;
    return Math.round(price * 100) / 100.0;
  }

  private static String normalizeTicker(String ticker) {
    String symbol = ticker == null ? "" : ticker.strip().toUpperCase(Locale.ROOT);
    if ("XIU.TO".equals(symbol) || "XIU.TRT".equals(symbol)) {
      return "XIU";
    }
    return symbol;
  }

  private static String normalizeBenchmark(String benchmarkSymbol) {
    String symbol = normalizeTicker(benchmarkSymbol);
    if ("S&P 500".equals(symbol)) {
      return "SPY";
    }
    if ("TSX".equals(symbol)) {
      return "XIU";
    }
    return symbol;
  }

  /** Weekly dates from start to end, always including both ends. */
  private static List<LocalDate> pointDates(LocalDate startDate, LocalDate endDate) {
    List<LocalDate> dates = new ArrayList<>();
    if (startDate == null || endDate == null || startDate.isAfter(endDate)) {
      return dates;
    }
    LocalDate date = startDate;
    while (date.isBefore(endDate)) {
      dates.add(date);
      date = date.plusDays(DAYS_BETWEEN_POINTS);
    }
    dates.add(endDate);
    return dates;
  }
}
