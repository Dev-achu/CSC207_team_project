package data_access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import entity.Benchmark;
import entity.Portfolio;
import entity.PricePoint;
import entity.Security;
import entity.StockSnapshot;
import entity.Transaction;
import entity.TransactionType;
import interface_adapter.dashboard.AddTransactionController;
import interface_adapter.dashboard.DashboardPresenter;
import interface_adapter.dashboard.DashboardViewModel;
import interface_adapter.stock_lookup.StockLookupPresenter;
import interface_adapter.stock_lookup.StockLookupState;
import interface_adapter.stock_lookup.StockLookupViewModel;
import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import use_case.dashboard.AddTransactionInteractor;
import use_case.performance.PerformanceStockDataAccessInterface;
import use_case.stock_lookup.StockDataException;
import use_case.stock_lookup.StockLookupDataAccessInterface;
import use_case.stock_lookup.StockLookupInputData;
import use_case.stock_lookup.StockLookupInteractor;

/** Tests stock lookup, dashboard quotes, and performance history with stubbed API responses. */
class AlphaVantageStockDataAccessTest {
  private static final String QUOTE =
      "{\"Global Quote\":{\"05. price\":\"191.25\","
          + "\"07. latest trading day\":\"2026-01-06\"}}";
  private static final String DAILY =
      "{\"Time Series (Daily)\":{\"2026-01-06\":{\"4. close\":\"191.25\"},"
          + "\"2026-01-05\":{\"4. close\":\"190.00\"}}}";
  private static final String OVERVIEW =
      "{\"Name\":\"Apple Inc.\",\"PERatio\":\"25.4\","
          + "\"52WeekLow\":\"None\",\"52WeekHigh\":\"220.00\"}";

  /**
   * Checks that lookup results can supply dashboard quotes and performance history without extra
   * calls.
   */
  @Test
  void parsesQuoteAndSortedHistoryAndCachesRequestsForDashboard() throws Exception {
    List<URI> requests = new ArrayList<>();
    Clock clock = Clock.fixed(Instant.parse("2026-01-07T00:00:00Z"), ZoneOffset.UTC);
    AlphaVantageStockDataAccess dataAccess =
        new AlphaVantageStockDataAccess(
            "test-key",
            clock,
            uri -> {
              requests.add(uri);
              return response(uri);
            });

    StockLookupDataAccessInterface.Result result = dataAccess.lookup("AAPL");
    assertEquals("Apple Inc.", result.getSnapshot().getQuote().getSecurity().getName());
    assertEquals(191.25, result.getSnapshot().getQuote().getClose());
    assertEquals(LocalDate.of(2026, 1, 5), result.getSnapshot().getHistory().get(0).getDate());
    assertEquals(25.4, result.getSnapshot().getMetrics().getPriceToEarnings().orElseThrow());
    assertFalse(result.getSnapshot().getMetrics().getWeek52Low().isPresent());
    assertEquals(220.0, result.getSnapshot().getMetrics().getWeek52High().orElseThrow());

    dataAccess.lookup("AAPL");
    Security security = dataAccess.findSecurity("AAPL");
    assertNotNull(security);
    assertEquals("Apple Inc.", security.getName());
    assertEquals(191.25, dataAccess.getCurrentPrice("AAPL"));
    LocalDate day = LocalDate.of(2026, 1, 5);
    List<PricePoint> prices = dataAccess.getPriceHistory("AAPL", day, day);
    assertEquals(1, prices.size());
    assertEquals(190.0, prices.get(0).getClose());
    assertEquals(3, requests.size());
    assertTrue(requests.get(0).toString().contains("function=GLOBAL_QUOTE&symbol=AAPL"));
  }

  /** Checks weekly closes, benchmark symbol mapping, and cache reuse across date queries. */
  @Test
  void longBenchmarkRangeUsesRealWeeklyClosesAndCachesBySymbol() {
    List<URI> requests = new ArrayList<>();
    Clock clock = Clock.fixed(Instant.parse("2026-01-07T00:00:00Z"), ZoneOffset.UTC);
    PerformanceStockDataAccessInterface dataAccess =
        new AlphaVantageStockDataAccess(
            "test-key",
            clock,
            uri -> {
              requests.add(uri);
              return "{\"Weekly Time Series\":{\"2026-01-02\":{\"4. close\":\"210\"},"
                  + "\"2025-07-04\":{\"4. close\":\"200\"},\"2025-06-27\":{\"4. close\":\"195\"}}}";
            });
    LocalDate start = LocalDate.of(2025, 7, 4);
    LocalDate end = LocalDate.of(2026, 1, 2);

    Benchmark benchmark = dataAccess.getBenchmarkSeries("TSX", start, end);

    assertNotNull(benchmark);
    assertEquals("XIU.TRT", benchmark.getSymbol());
    assertEquals(0.05, benchmark.getTotalReturn(start, end), 0.0001);
    assertEquals(2, dataAccess.getPriceHistory("XIU", start, end).size());
    assertEquals(1, requests.size());
    assertTrue(
        requests.get(0).getQuery().startsWith("function=TIME_SERIES_WEEKLY&symbol=XIU.TRT&"));
  }

  @Test
  void emptyOverviewStillReturnsQuoteAndHistory() throws Exception {
    AlphaVantageStockDataAccess dataAccess =
        dataAccess(uri -> uri.getQuery().contains("function=OVERVIEW") ? "{}" : response(uri));

    StockLookupDataAccessInterface.Result result = dataAccess.lookup("AAPL");

    assertEquals(2, result.getSnapshot().getHistory().size());
    assertFalse(result.getSnapshot().getMetrics().getPriceToEarnings().isPresent());
  }

  /**
   * Checks that an overview outage leaves the price data visible and the warning survives a cache
   * hit.
   */
  @Test
  void failedOverviewStillDisplaysQuoteHistoryAndWarning() {
    AlphaVantageStockDataAccess dataAccess =
        dataAccess(
            uri -> {
              if (uri.getQuery().contains("function=OVERVIEW")) {
                throw new IOException("offline");
              }
              return response(uri);
            });
    StockLookupViewModel viewModel = new StockLookupViewModel();
    StockLookupInteractor interactor =
        new StockLookupInteractor(dataAccess, new StockLookupPresenter(viewModel));
    StockLookupInputData input = new StockLookupInputData("AAPL");

    interactor.execute(input);

    StockLookupState state = viewModel.getState();
    assertTrue(state.hasResult());
    assertEquals(191.25, state.getPrice());
    assertEquals(List.of(190.0, 191.25), state.getCloses());
    assertEquals(
        "P/E: Unavailable     52-week low: Unavailable     52-week high: Unavailable",
        state.getMetrics());
    assertEquals(
        "Fundamentals are unavailable. Could not reach Alpha Vantage. "
            + "Check your connection and try again.",
        state.getStatus());

    interactor.execute(input);

    assertEquals(state.getStatus(), viewModel.getState().getStatus());
  }

  @Test
  void emptyQuoteReportsUnknownTicker() {
    AlphaVantageStockDataAccess dataAccess = dataAccess(uri -> "{\"Global Quote\":{}}");

    StockDataException failure =
        assertThrows(StockDataException.class, () -> dataAccess.lookup("UNKNOWN"));

    assertEquals("Ticker not found: UNKNOWN.", failure.getMessage());
  }

  @Test
  void rateLimitInformationBecomesUserFacingError() {
    AlphaVantageStockDataAccess dataAccess =
        dataAccess(
            uri -> "{\"Information\":\"Our standard API rate limit is 25 requests per day.\"}");

    StockDataException failure =
        assertThrows(StockDataException.class, () -> dataAccess.lookup("AAPL"));

    assertTrue(failure.getMessage().contains("request limit"));
  }

  @Test
  void overviewLimitLeavesPricesAvailableAndRetriesFundamentalsAfterOneMinute() throws Exception {
    MutableClock clock = new MutableClock();
    AlphaVantageStockDataAccess dataAccess =
        new AlphaVantageStockDataAccess(
            "test-key",
            clock,
            uri -> {
              if (uri.getQuery().startsWith("function=OVERVIEW")
                  && clock.instant().equals(Instant.EPOCH)) {
                return "{\"Information\":\"Our standard API rate limit is 25 requests per day.\"}";
              }
              return response(uri);
            });

    assertTrue(dataAccess.lookup("AAPL").getFundamentalsWarning().contains("request limit"));
    assertTrue(dataAccess.lookup("MSFT").getFundamentalsWarning().contains("request limit"));

    clock.now = clock.now.plus(Duration.ofMinutes(1));
    assertEquals("", dataAccess.lookup("IBM").getFundamentalsWarning());
  }

  @Test
  void networkFailureUsesLastSuccessfulSnapshotAfterExpiry() throws Exception {
    MutableClock clock = new MutableClock();
    AlphaVantageStockDataAccess dataAccess =
        new AlphaVantageStockDataAccess(
            "test-key",
            clock,
            uri -> {
              if (clock.instant().isAfter(Instant.EPOCH)) {
                throw new IOException("offline");
              }
              return response(uri);
            });

    StockLookupDataAccessInterface.Result original = dataAccess.lookup("AAPL");
    clock.now = clock.now.plus(Duration.ofHours(2));
    StockLookupDataAccessInterface.Result cached = dataAccess.lookup("AAPL");

    assertEquals(original.getSnapshot(), cached.getSnapshot());
    assertTrue(cached.getCacheReason().contains("Could not reach Alpha Vantage"));
    assertThrows(StockDataException.class, () -> dataAccess.lookup("MSFT"));
  }

  /** Checks that an expired cache supplies only in-range closes for the requested ticker. */
  @Test
  void performanceRetainsInRangeHistoryWhenRefreshFails() {
    MutableClock clock = new MutableClock();
    clock.now = Instant.parse("2026-01-07T00:00:00Z");
    Instant fetchedAt = clock.instant();
    List<URI> requests = new ArrayList<>();
    AlphaVantageStockDataAccess dataAccess =
        new AlphaVantageStockDataAccess(
            "test-key",
            clock,
            uri -> {
              requests.add(uri);
              if (!clock.instant().equals(fetchedAt)) {
                throw new IOException("offline");
              }
              return DAILY;
            });
    LocalDate day = LocalDate.of(2026, 1, 5);
    assertEquals(2, dataAccess.getPriceHistory("AAPL", day, day.plusDays(1)).size());
    clock.now = fetchedAt.plus(Duration.ofHours(1));
    List<PricePoint> cached = dataAccess.getPriceHistory(" aapl ", day, day);
    assertEquals(1, cached.size());
    assertEquals(190.0, cached.get(0).getClose());
    assertTrue(dataAccess.getPriceHistory("MSFT", day, day).isEmpty());
    assertTrue(dataAccess.getPriceHistory("AAPL", day.plusDays(1), day).isEmpty());
    assertEquals(3, requests.size());
  }

  /** Checks that demo data is labeled and unavailable demo symbols preserve the provider error. */
  @Test
  void unsupportedDemoTickerKeepsTheProviderError() throws Exception {
    AlphaVantageStockDataAccess primary =
        dataAccess(
            uri -> {
              throw new IOException("offline");
            });
    FallbackStockDataAccess fallback = new FallbackStockDataAccess(primary, null);

    assertTrue(fallback.lookup("AAPL").isDemoData());
    StockDataException failure =
        assertThrows(StockDataException.class, () -> fallback.lookup("CUSTOM"));
    assertTrue(failure.getMessage().contains("Could not reach Alpha Vantage"));
  }

  /** Checks that a failed weekly request leaves the available daily closes usable. */
  @Test
  void weeklyFailureRetainsAvailableDailyCloses() {
    LocalDate firstDaily = LocalDate.of(2025, 9, 29);
    String dailyRows =
        IntStream.range(0, 100)
            .mapToObj(day -> "\"" + firstDaily.plusDays(day) + "\":{\"4. close\":\"190.00\"}")
            .collect(Collectors.joining(","));
    List<URI> requests = new ArrayList<>();
    Clock clock = Clock.fixed(Instant.parse("2026-01-07T00:00:00Z"), ZoneOffset.UTC);
    AlphaVantageStockDataAccess dataAccess =
        new AlphaVantageStockDataAccess(
            "test-key",
            clock,
            uri -> {
              requests.add(uri);
              if (uri.getQuery().startsWith("function=TIME_SERIES_WEEKLY")) {
                throw new IOException("weekly unavailable");
              }
              return "{\"Time Series (Daily)\":{" + dailyRows + "}}";
            });

    List<PricePoint> history =
        dataAccess.getPriceHistory("AAPL", firstDaily.minusDays(1), firstDaily.plusDays(1));

    assertEquals(2, history.size());
    assertEquals(firstDaily, history.get(0).getDate());
    assertEquals(2, requests.size());
    assertTrue(requests.get(1).getQuery().startsWith("function=TIME_SERIES_WEEKLY"));
  }

  /** Checks that a provider response with only a company name still gets a fundamentals warning. */
  @Test
  void overviewWithANameButNoValidMetricsReportsWarning() throws Exception {
    AlphaVantageStockDataAccess dataAccess =
        dataAccess(
            uri ->
                uri.getQuery().contains("function=OVERVIEW")
                    ? "{\"Name\":\"Apple Inc.\",\"PERatio\":\"None\"}"
                    : response(uri));

    assertTrue(dataAccess.lookup("AAPL").getFundamentalsWarning().contains("unavailable"));
  }

  @Test
  void missingApiKeyNeverSendsARequest() {
    AlphaVantageStockDataAccess dataAccess =
        new AlphaVantageStockDataAccess(
            "",
            Clock.systemUTC(),
            uri -> fail("A lookup without an API key should not send a request."));

    StockDataException failure =
        assertThrows(StockDataException.class, () -> dataAccess.lookup("AAPL"));

    assertTrue(failure.getMessage().contains("ALPHAVANTAGE_API_KEY"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"[", "[]"})
  void malformedOrNonObjectResponsesAreRejected(String body) {
    AlphaVantageStockDataAccess dataAccess = dataAccess(uri -> body);

    assertInvalidResponse(dataAccess);
  }

  @ParameterizedTest
  @ValueSource(strings = {"NaN", "0"})
  void invalidQuotePricesAreRejected(String price) {
    AlphaVantageStockDataAccess dataAccess = dataAccess(uri -> QUOTE.replace("191.25", price));

    assertInvalidResponse(dataAccess);
  }

  @Test
  void missingHistoryReportsUnavailable() {
    AlphaVantageStockDataAccess dataAccess =
        dataAccess(uri -> uri.getQuery().contains("TIME_SERIES_DAILY") ? "{}" : response(uri));

    StockDataException failure =
        assertThrows(StockDataException.class, () -> dataAccess.lookup("AAPL"));

    assertEquals("Price history is unavailable for AAPL.", failure.getMessage());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"Time Series (Daily)\":{\"yesterday\":{\"4. close\":190}}}",
        "{\"Time Series (Daily)\":{\"2026-01-05\":{}}}"
      })
  void malformedHistoryRowsFailTheLookup(String body) {
    AlphaVantageStockDataAccess dataAccess =
        dataAccess(uri -> uri.getQuery().contains("TIME_SERIES_DAILY") ? body : response(uri));

    assertInvalidResponse(dataAccess);
  }

  @Test
  void accessDenialDoesNotExposeProviderMessage() {
    AlphaVantageStockDataAccess dataAccess =
        dataAccess(uri -> "{\"Information\":\"Invalid API key test-key\"}");

    StockDataException failure =
        assertThrows(StockDataException.class, () -> dataAccess.lookup("AAPL"));

    assertEquals(
        "Alpha Vantage denied the request. Check your API key and plan.", failure.getMessage());
    assertFalse(failure.getMessage().contains("test-key"));
  }

  @Test
  void cacheIsIsolatedByTickerAndRefreshesAtExpiration() throws Exception {
    MutableClock clock = new MutableClock();
    List<URI> requests = new ArrayList<>();
    AlphaVantageStockDataAccess dataAccess =
        new AlphaVantageStockDataAccess(
            " test&key ",
            clock,
            uri -> {
              requests.add(uri);
              return clock.instant().equals(Instant.EPOCH)
                  ? response(uri)
                  : response(uri).replace("191.25", "200");
            });
    StockSnapshot first = dataAccess.lookup("AAPL").getSnapshot();
    assertEquals(
        "MSFT", dataAccess.lookup("MSFT").getSnapshot().getQuote().getSecurity().getTicker());

    clock.now = clock.now.plus(Duration.ofMinutes(59));
    assertSame(first, dataAccess.lookup("AAPL").getSnapshot());
    assertEquals(6, requests.size());
    assertTrue(requests.get(0).getRawQuery().endsWith("apikey=test%26key"));

    clock.now = clock.now.plus(Duration.ofMinutes(1));
    StockLookupDataAccessInterface.Result refreshed = dataAccess.lookup("AAPL");
    assertEquals(200.0, refreshed.getSnapshot().getQuote().getClose());
    assertTrue(refreshed.getCacheReason().isEmpty());
    assertEquals(9, requests.size());
  }

  @Test
  void buyAfterStockLookupRecordsTradeAndReusesMarketQuote() throws Exception {
    List<URI> requests = new ArrayList<>();
    AlphaVantageStockDataAccess dataAccess =
        dataAccess(
            uri -> {
              requests.add(uri);
              return response(uri);
            });
    InMemoryPortfolioRepository portfolios = new InMemoryPortfolioRepository();
    DashboardViewModel dashboard = new DashboardViewModel();
    AddTransactionController controller =
        new AddTransactionController(
            new AddTransactionInteractor(
                portfolios, dataAccess, new DashboardPresenter(dashboard)));
    StockSnapshot lookup = dataAccess.lookup("AAPL").getSnapshot();
    LocalDate tradeDate = LocalDate.of(2026, 1, 4);

    controller.execute(
        "diego", lookup.getQuote().getSecurity().getTicker(), "BUY", 2, 175, tradeDate);

    Portfolio portfolio = portfolios.findByOwner("diego");
    assertNotNull(portfolio);
    assertEquals(1, portfolio.getTransactions().size());
    Transaction trade = portfolio.getTransactions().get(0);
    assertEquals(TransactionType.BUY, trade.getType());
    assertEquals(tradeDate, trade.getDate());
    assertEquals(175.0, trade.getPrice());
    assertEquals(2.0, portfolio.getQuantityOwned("AAPL"));
    assertEquals("$382.50", dashboard.getState().getTotalValue());
    assertTrue(dashboard.getState().getError().isEmpty());
    assertEquals(3, requests.size());
  }

  @Test
  void infersAssetClassForBondsCommoditiesCashAndStocks() {
    assertEquals(
        entity.AssetClass.STOCK, AlphaVantageStockDataAccess.inferAssetClass("AAPL", "Apple Inc."));
    assertEquals(
        entity.AssetClass.BOND,
        AlphaVantageStockDataAccess.inferAssetClass("BND", "Vanguard Total Bond Market ETF"));
    assertEquals(
        entity.AssetClass.COMMODITY,
        AlphaVantageStockDataAccess.inferAssetClass("GLD", "SPDR Gold Shares"));
    assertEquals(
        entity.AssetClass.CASH,
        AlphaVantageStockDataAccess.inferAssetClass("CASH", "Cash Reserve"));
  }

  private void assertInvalidResponse(AlphaVantageStockDataAccess dataAccess) {
    StockDataException failure =
        assertThrows(StockDataException.class, () -> dataAccess.lookup("AAPL"));
    assertEquals("Alpha Vantage returned an invalid response.", failure.getMessage());
  }

  private AlphaVantageStockDataAccess dataAccess(
      AlphaVantageStockDataAccess.ResponseSource source) {
    return new AlphaVantageStockDataAccess("test-key", Clock.systemUTC(), source);
  }

  private static String response(URI uri) {
    String function = uri.getQuery().split("&", 2)[0];
    switch (function) {
      case "function=GLOBAL_QUOTE":
        return QUOTE;
      case "function=TIME_SERIES_DAILY":
        return DAILY;
      case "function=OVERVIEW":
        return OVERVIEW;
      default:
        throw new AssertionError("Unexpected function: " + function);
    }
  }

  /** Lets cache tests advance time without waiting. */
  private static class MutableClock extends Clock {
    private Instant now = Instant.EPOCH;

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return Clock.fixed(now, zone);
    }

    @Override
    public Instant instant() {
      return now;
    }
  }
}
