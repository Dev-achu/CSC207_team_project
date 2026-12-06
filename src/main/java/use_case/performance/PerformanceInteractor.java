package use_case.performance;

import entity.Benchmark;
import entity.Portfolio;
import entity.PricePoint;
import entity.Security;
import entity.Transaction;
import entity.TransactionType;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import use_case.InflationDataGateway;
import use_case.PortfolioRepository;

/**
 * UC4 Performance vs. Benchmark & Inflation: computes a portfolio's simple total return (nominal
 * and inflation-adjusted) over a date range and compares it side by side against a selected market
 * benchmark (e.g. S&P 500, TSX) and CPI inflation.
 *
 * <p>Error cases: invalid date range, portfolio has no history in the range, benchmark data
 * unavailable, or CPI data unavailable.
 */
public class PerformanceInteractor implements PerformanceInputBoundary {
  private final PortfolioRepository portfolioRepository;
  private final PerformanceStockDataAccessInterface stockDataAccess;
  private final InflationDataGateway inflationDataGateway;
  private final PerformanceOutputBoundary presenter;

  /** Creates a new {@code PerformanceInteractor}. */
  public PerformanceInteractor(
      PortfolioRepository portfolioRepository,
      PerformanceStockDataAccessInterface stockDataAccess,
      InflationDataGateway inflationDataGateway,
      PerformanceOutputBoundary presenter) {
    this.portfolioRepository = portfolioRepository;
    this.stockDataAccess = stockDataAccess;
    this.inflationDataGateway = inflationDataGateway;
    this.presenter = presenter;
  }

  @Override
  public void execute(PerformanceInputData inputData) {
    // 1. Validate the date range and benchmark input.
    LocalDate startDate = inputData.getStartDate();
    LocalDate endDate = inputData.getEndDate();
    if (startDate == null || endDate == null) {
      presenter.prepareFailView("Start date and end date are required.");
      return;
    }
    if (!startDate.isBefore(endDate)) {
      presenter.prepareFailView("Start date must be before end date.");
      return;
    }
    String benchmarkSymbol =
        inputData.getBenchmarkSymbol() == null ? "" : inputData.getBenchmarkSymbol().trim();
    if (benchmarkSymbol.isEmpty()) {
      presenter.prepareFailView("Please select a benchmark.");
      return;
    }

    // 2. Load the user's portfolio and check that it has history in the range.
    Portfolio portfolio = portfolioRepository.findByOwner(inputData.getUsername());
    if (portfolio == null || !hasHistoryInRange(portfolio, startDate, endDate)) {
      presenter.prepareFailView("Portfolio has no history in the selected date range.");
      return;
    }
    Set<String> activeTickers = activeTickersInRange(portfolio, startDate, endDate);
    if (use_case.PortfolioQuoteCurrency.mixesMarkets(activeTickers.stream())) {
      presenter.prepareFailView(use_case.PortfolioQuoteCurrency.MIXED_MARKETS);
      return;
    }

    // 3. Fetch benchmark and CPI series over the same range.
    Benchmark benchmark = stockDataAccess.getBenchmarkSeries(benchmarkSymbol, startDate, endDate);
    if (benchmark == null || !benchmark.hasDataInRange(startDate, endDate)) {
      presenter.prepareFailView("Benchmark data is unavailable for " + benchmarkSymbol + ".");
      return;
    }

    Benchmark cpi = inflationDataGateway.getCpiSeries(startDate, endDate);
    if (cpi == null || !cpi.hasDataInRange(startDate, endDate)) {
      presenter.prepareFailView("CPI data is unavailable for the selected date range.");
      return;
    }

    // 4. Load price history for all securities active during [startDate, endDate].
    Map<String, List<PricePoint>> securityPrices =
        loadSecurityPriceHistories(activeTickers, startDate, endDate);
    if (stockDataAccess.requiresCoverageCheck()) {
      if (hasIncompleteTradingRange(benchmark.getSeries(), startDate, endDate)) {
        presenter.prepareFailView(
            "Market history only partially covers the requested benchmark period.");
        return;
      }
      Map<String, LocalDate> firstTradeDates = new HashMap<>();
      for (Transaction trade : portfolio.getTransactions()) {
        String ticker = trade.getSecurity().getTicker();
        if (!activeTickers.contains(ticker)
            || trade.getDate().isAfter(endDate)
            || trade.getSecurity().isCash()) {
          continue;
        }
        firstTradeDates.merge(
            ticker, trade.getDate(), (first, next) -> first.isBefore(next) ? first : next);
      }
      for (Map.Entry<String, LocalDate> trade : firstTradeDates.entrySet()) {
        LocalDate firstRequiredDay =
            trade.getValue().isAfter(startDate) ? trade.getValue() : startDate;
        if (hasIncompleteTradingRange(
            securityPrices.get(trade.getKey()), firstRequiredDay, endDate)) {
          presenter.prepareFailView(
              "Market history for "
                  + trade.getKey()
                  + " does not cover the requested holding period.");
          return;
        }
      }
    }

    // 5. Compute nominal returns, inflation rate, and inflation-adjusted (real) returns.
    double startPortfolioValue = computePortfolioValueAt(portfolio, startDate, securityPrices);
    double portfolioNominalReturn =
        computePortfolioCumulativeReturn(
            portfolio, startDate, endDate, startPortfolioValue, securityPrices);
    double benchmarkNominalReturn = benchmark.getTotalReturn(startDate, endDate);
    double inflationRate = cpi.getTotalReturn(startDate, endDate);

    double portfolioRealReturn = computeRealReturn(portfolioNominalReturn, inflationRate);
    double benchmarkRealReturn = computeRealReturn(benchmarkNominalReturn, inflationRate);

    boolean beatingBenchmark = portfolioNominalReturn > benchmarkNominalReturn;
    boolean beatingInflation = portfolioNominalReturn > inflationRate;

    // 6. Build the side-by-side comparison series across the date range.
    List<ComparisonPoint> series =
        buildComparisonSeries(
            portfolio, benchmark, cpi, startDate, endDate, startPortfolioValue, securityPrices);

    presenter.prepareSuccessView(
        new PerformanceOutputData(
            portfolio.getName(),
            benchmark.getName(),
            startDate,
            endDate,
            portfolioNominalReturn,
            portfolioRealReturn,
            benchmarkNominalReturn,
            benchmarkRealReturn,
            inflationRate,
            beatingBenchmark,
            beatingInflation,
            series));
  }

  /** Allows a week for weekends, exchange holidays, and weekly benchmark observations. */
  private boolean hasIncompleteTradingRange(
      List<PricePoint> prices, LocalDate start, LocalDate end) {
    List<PricePoint> inRange =
        prices.stream()
            .filter(point -> !point.getDate().isBefore(start) && !point.getDate().isAfter(end))
            .sorted(java.util.Comparator.comparing(PricePoint::getDate))
            .collect(java.util.stream.Collectors.toList());
    if (inRange.isEmpty()
        || (!start.equals(end) && inRange.size() < 2)
        || inRange.get(0).getDate().isAfter(start.plusDays(7))
        || inRange.get(inRange.size() - 1).getDate().isBefore(end.minusDays(7))) {
      return true;
    }
    for (int index = 1; index < inRange.size(); index++) {
      if (inRange.get(index).getDate().isAfter(inRange.get(index - 1).getDate().plusDays(10))) {
        return true;
      }
    }
    return false;
  }

  /**
   * Checks whether the portfolio holds any shares entering {@code startDate} or has any BUY
   * transaction during {@code [startDate, endDate]}.
   */
  private boolean hasHistoryInRange(Portfolio portfolio, LocalDate startDate, LocalDate endDate) {
    Map<String, Double> quantitiesAtStart = getQuantitiesAt(portfolio, startDate);
    for (double qty : quantitiesAtStart.values()) {
      if (qty > 0) {
        return true;
      }
    }
    for (Transaction t : portfolio.getTransactions()) {
      if (!t.getDate().isBefore(startDate)
          && !t.getDate().isAfter(endDate)
          && t.getType() == TransactionType.BUY) {
        return true;
      }
    }
    return false;
  }

  /** Returns tickers held at {@code startDate} or traded during {@code [startDate, endDate]}. */
  private Set<String> activeTickersInRange(
      Portfolio portfolio, LocalDate startDate, LocalDate endDate) {
    Set<String> active = new LinkedHashSet<>();
    for (Map.Entry<String, Double> entry : getQuantitiesAt(portfolio, startDate).entrySet()) {
      if (entry.getValue() > 0) {
        active.add(entry.getKey());
      }
    }
    for (Transaction t : portfolio.getTransactions()) {
      if (!t.getDate().isBefore(startDate) && !t.getDate().isAfter(endDate)) {
        active.add(t.getSecurity().getTicker());
      }
    }
    return active;
  }

  private Map<String, List<PricePoint>> loadSecurityPriceHistories(
      Set<String> activeTickers, LocalDate startDate, LocalDate endDate) {
    Map<String, List<PricePoint>> histories = new HashMap<>();
    for (String ticker : activeTickers) {
      List<PricePoint> sorted = new ArrayList<>();
      if (Security.isCashTicker(ticker)) {
        // Cash has no market history; it is valued at its $1 trade price instead.
        histories.put(ticker, sorted);
        continue;
      }
      List<PricePoint> raw = stockDataAccess.getPriceHistory(ticker, startDate, endDate);
      if (raw != null) {
        sorted.addAll(raw);
        sorted.sort(Comparator.comparing(PricePoint::getDate));
      }
      histories.put(ticker, sorted);
    }
    return histories;
  }

  /**
   * Computes the simple total return of the portfolio from {@code startDate} up to {@code
   * targetDate}. Uses {@code (endingWealth - baseCapital) / baseCapital}, where {@code baseCapital}
   * is the portfolio's market value at {@code startDate} plus any purchases made after {@code
   * startDate} up to {@code targetDate}, and {@code endingWealth} is the portfolio's market value
   * at {@code targetDate} plus any sales proceeds after {@code startDate} up to {@code targetDate}.
   */
  private double computePortfolioCumulativeReturn(
      Portfolio portfolio,
      LocalDate startDate,
      LocalDate targetDate,
      double startPortfolioValue,
      Map<String, List<PricePoint>> securityPrices) {
    double buysAfterStart = 0;
    double sellsAfterStart = 0;
    for (Transaction t : portfolio.getTransactions()) {
      if (t.getDate().isAfter(startDate) && !t.getDate().isAfter(targetDate)) {
        if (t.getType() == TransactionType.BUY) {
          buysAfterStart += t.getQuantity() * t.getPrice();
        } else {
          sellsAfterStart += t.getQuantity() * t.getPrice();
        }
      }
    }
    double baseCapital = startPortfolioValue + buysAfterStart;
    if (baseCapital <= 0) {
      return 0;
    }
    double currentPortfolioValue = computePortfolioValueAt(portfolio, targetDate, securityPrices);
    double endingWealth = currentPortfolioValue + sellsAfterStart;
    return (endingWealth - baseCapital) / baseCapital;
  }

  private double computePortfolioValueAt(
      Portfolio portfolio, LocalDate date, Map<String, List<PricePoint>> securityPrices) {
    Map<String, Double> quantities = getQuantitiesAt(portfolio, date);
    double total = 0;
    for (Map.Entry<String, Double> entry : quantities.entrySet()) {
      double qty = entry.getValue();
      if (qty > 0) {
        double price = getSecurityPriceAt(portfolio, entry.getKey(), date, securityPrices);
        total += qty * price;
      }
    }
    return total;
  }

  private Map<String, Double> getQuantitiesAt(Portfolio portfolio, LocalDate date) {
    List<Transaction> chronologically = new ArrayList<>();
    for (Transaction t : portfolio.getTransactions()) {
      if (!t.getDate().isAfter(date)) {
        chronologically.add(t);
      }
    }
    // Replay in chronological order with BUY before SELL on the same date.
    chronologically.sort(
        Comparator.comparing(Transaction::getDate)
            .thenComparingInt(t -> t.getType() == TransactionType.BUY ? 0 : 1));
    Map<String, Double> quantities = new LinkedHashMap<>();
    for (Transaction t : chronologically) {
      String ticker = t.getSecurity().getTicker();
      double current = quantities.getOrDefault(ticker, 0.0);
      if (t.getType() == TransactionType.BUY) {
        quantities.put(ticker, current + t.getQuantity());
      } else {
        double remaining = current - t.getQuantity();
        quantities.put(ticker, remaining <= 1e-9 ? 0.0 : remaining);
      }
    }
    return quantities;
  }

  private double getSecurityPriceAt(
      Portfolio portfolio,
      String ticker,
      LocalDate date,
      Map<String, List<PricePoint>> securityPrices) {
    List<PricePoint> history = securityPrices.get(ticker);
    if (history != null && !history.isEmpty()) {
      PricePoint chosen = history.get(0);
      for (PricePoint point : history) {
        if (!point.getDate().isAfter(date)) {
          chosen = point;
        } else {
          break;
        }
      }
      return chosen.getClose();
    }
    // Fallback to the latest transaction price on or before the given date, or earliest after it.
    Transaction onOrBefore = null;
    Transaction earliestAfter = null;
    for (Transaction t : portfolio.getTransactions()) {
      if (!t.getSecurity().getTicker().equals(ticker)) {
        continue;
      }
      if (!t.getDate().isAfter(date)) {
        if (onOrBefore == null || !t.getDate().isBefore(onOrBefore.getDate())) {
          onOrBefore = t;
        }
      } else if (earliestAfter == null || t.getDate().isBefore(earliestAfter.getDate())) {
        earliestAfter = t;
      }
    }
    Transaction chosen = onOrBefore != null ? onOrBefore : earliestAfter;
    return chosen == null ? 0 : chosen.getPrice();
  }

  private static double computeRealReturn(double nominalReturn, double inflationRate) {
    return (1.0 + nominalReturn) / (1.0 + inflationRate) - 1.0;
  }

  private List<ComparisonPoint> buildComparisonSeries(
      Portfolio portfolio,
      Benchmark benchmark,
      Benchmark cpi,
      LocalDate startDate,
      LocalDate endDate,
      double startPortfolioValue,
      Map<String, List<PricePoint>> securityPrices) {
    List<PricePoint> benchmarkPoints = benchmark.getPointsInRange(startDate, endDate);
    List<PricePoint> cpiPoints = cpi.getPointsInRange(startDate, endDate);
    double benchmarkStart = benchmarkPoints.get(0).getClose();
    double cpiStart = cpiPoints.get(0).getClose();

    List<ComparisonPoint> series = new ArrayList<>();
    for (PricePoint bmPoint : benchmarkPoints) {
      LocalDate date = bmPoint.getDate();
      double portfolioReturn =
          computePortfolioCumulativeReturn(
              portfolio, startDate, date, startPortfolioValue, securityPrices);
      double benchmarkReturn = (bmPoint.getClose() - benchmarkStart) / benchmarkStart;
      double cpiReturn = (cpi.getCloseOnOrBefore(date) - cpiStart) / cpiStart;
      series.add(new ComparisonPoint(date, portfolioReturn, benchmarkReturn, cpiReturn));
    }
    return series;
  }
}
