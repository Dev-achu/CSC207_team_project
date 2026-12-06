package data_access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import entity.Benchmark;
import entity.PricePoint;
import entity.Security;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import use_case.MarketPriceSource;
import use_case.dashboard.PriceUnavailableException;
import use_case.stock_lookup.StockDataException;
import use_case.stock_lookup.StockLookupDataAccessInterface;

/** Unit tests for {@link FallbackStockDataAccess}. */
class FallbackStockDataAccessTest {
  private static final LocalDate TODAY = LocalDate.of(2026, 11, 20);
  private static final Clock FIXED_CLOCK =
      Clock.fixed(Instant.parse("2026-11-20T18:00:00Z"), ZoneOffset.UTC);

  @TempDir Path tempDir;

  @Test
  void lookupFallsBackToDemoWhenPrimaryFailsWithQuotaOrMissingKey() throws Exception {
    FallbackStockDataAccess gateway =
        new FallbackStockDataAccess(
            new AlphaVantageStockDataAccess(""),
            new DemoStockDataAccess(TODAY),
            null,
            new DemoInflationDataGateway(TODAY));

    StockLookupDataAccessInterface.Result result = gateway.lookup("AAPL");

    assertTrue(result.isDemoData());
    assertEquals("AAPL", result.getSnapshot().getQuote().getSecurity().getTicker());
    assertEquals(190.0, result.getSnapshot().getQuote().getClose(), 1e-6);
  }

  @Test
  void lookupPreservesTickerNotFoundWithoutFallingBackToDemo() {
    AlphaVantageStockDataAccess primary =
        new AlphaVantageStockDataAccess(
            "test-key", FIXED_CLOCK, uri -> "{\"Error Message\":\"Invalid API call.\"}");
    FallbackStockDataAccess gateway =
        new FallbackStockDataAccess(
            primary, new DemoStockDataAccess(TODAY), null, new DemoInflationDataGateway(TODAY));

    StockDataException error =
        assertThrows(StockDataException.class, () -> gateway.lookup("AAPL"));
    assertTrue(error.getMessage().startsWith("Ticker not found:"));
  }

  @Test
  void lookupAndMarketPriceThrowPrimaryErrorWhenDemoDisabled() {
    FallbackStockDataAccess gateway =
        new FallbackStockDataAccess(new AlphaVantageStockDataAccess(""), null, null, null);

    assertThrows(StockDataException.class, () -> gateway.lookup("AAPL"));
    assertThrows(PriceUnavailableException.class, () -> gateway.getMarketPrice("AAPL"));
    assertThrows(PriceUnavailableException.class, () -> gateway.findSecurity("AAPL"));
    assertTrue(gateway.getPriceHistory("AAPL", TODAY.minusMonths(1), TODAY).isEmpty());
    assertNull(gateway.getBenchmarkSeries("SPY", TODAY.minusMonths(1), TODAY));
  }

  @Test
  void findSecurityAndPricesFallBackToDemoIncludingTorontoAliases() throws Exception {
    FallbackStockDataAccess gateway =
        new FallbackStockDataAccess(
            new AlphaVantageStockDataAccess(""),
            new DemoStockDataAccess(TODAY),
            null,
            new DemoInflationDataGateway(TODAY));

    Security apple = gateway.findSecurity(" aapl ");
    Security xiu = gateway.findSecurity("XIU.TO");
    MarketPriceSource.Price xiuPrice = gateway.getMarketPrice("XIU.TRT");

    assertNotNull(apple);
    assertEquals("AAPL", apple.getTicker());
    assertNotNull(xiu);
    assertEquals("XIU", xiu.getTicker());
    assertEquals(38.0, xiuPrice.close, 1e-6);
    assertEquals(190.0, gateway.getCurrentPrice("AAPL"), 1e-6);
  }

  @Test
  void benchmarkAndHistoryFallBackToDemoForAliases() {
    FallbackStockDataAccess gateway =
        new FallbackStockDataAccess(
            new AlphaVantageStockDataAccess(""),
            new DemoStockDataAccess(TODAY),
            null,
            new DemoInflationDataGateway(TODAY));

    List<PricePoint> history = gateway.getPriceHistory("XIU.TO", TODAY.minusMonths(2), TODAY);
    Benchmark sp500 = gateway.getBenchmarkSeries("S&P 500", TODAY.minusMonths(2), TODAY);
    Benchmark tsx = gateway.getBenchmarkSeries("TSX", TODAY.minusMonths(2), TODAY);

    assertFalse(history.isEmpty());
    assertNotNull(sp500);
    assertEquals("S&P 500", sp500.getName());
    assertNotNull(tsx);
    assertEquals("S&P/TSX 60", tsx.getName());
  }

  @Test
  void cpiUsesPrimaryThenApiThenFallback() {
    LocalDate start = LocalDate.of(2025, 1, 1);
    LocalDate end = LocalDate.of(2025, 6, 1);
    InMemoryInflationDataGateway primaryInflation = new InMemoryInflationDataGateway();
    primaryInflation.addCpiPoint(LocalDate.of(2025, 1, 1), 300.0);
    primaryInflation.addCpiPoint(LocalDate.of(2025, 6, 1), 306.0);

    FallbackStockDataAccess withPrimary =
        new FallbackStockDataAccess(
            new AlphaVantageStockDataAccess(""),
            new DemoStockDataAccess(TODAY),
            primaryInflation,
            new DemoInflationDataGateway(TODAY));
    Benchmark primaryCpi = withPrimary.getCpiSeries(start, end);
    assertNotNull(primaryCpi);
    assertEquals(0.02, primaryCpi.getTotalReturn(start, end), 1e-6);

    FallbackStockDataAccess fallbackOnly =
        new FallbackStockDataAccess(
            new AlphaVantageStockDataAccess(""),
            new DemoStockDataAccess(TODAY),
            new InMemoryInflationDataGateway(),
            new DemoInflationDataGateway(TODAY));
    Benchmark demoCpi = fallbackOnly.getCpiSeries(TODAY.minusMonths(6), TODAY);
    assertNotNull(demoCpi);
    assertTrue(demoCpi.hasDataInRange(TODAY.minusMonths(6), TODAY));

    FallbackStockDataAccess noneAvailable =
        new FallbackStockDataAccess(
            new AlphaVantageStockDataAccess(""), null, new InMemoryInflationDataGateway(), null);
    assertNull(noneAvailable.getCpiSeries(start, end));
  }

  @Test
  void requiresCoverageCheckOnlyWhenDatabaseBackedAndNoDemoFallback() {
    DatabaseConnection db = new DatabaseConnection(tempDir.resolve("coverage.db"));
    AlphaVantageStockDataAccess dbPrimary =
        new AlphaVantageStockDataAccess("", new DatabaseMarketDataCache(db));

    FallbackStockDataAccess realMode = new FallbackStockDataAccess(dbPrimary, null, null, null);
    FallbackStockDataAccess demoMode =
        new FallbackStockDataAccess(dbPrimary, new DemoStockDataAccess(TODAY), null, null);
    FallbackStockDataAccess noDbMode =
        new FallbackStockDataAccess(new AlphaVantageStockDataAccess(""), null, null, null);

    assertTrue(realMode.requiresCoverageCheck());
    assertFalse(demoMode.requiresCoverageCheck());
    assertFalse(noDbMode.requiresCoverageCheck());
  }

  @Test
  void interruptedThreadDoesNotFallBackToDemoData() {
    FallbackStockDataAccess gateway =
        new FallbackStockDataAccess(
            new AlphaVantageStockDataAccess(""),
            new DemoStockDataAccess(TODAY),
            null,
            new DemoInflationDataGateway(TODAY));

    Thread.currentThread().interrupt();
    try {
      assertThrows(StockDataException.class, () -> gateway.lookup("AAPL"));
      assertThrows(PriceUnavailableException.class, () -> gateway.getMarketPrice("AAPL"));
    } finally {
      Thread.interrupted();
    }
  }
}
