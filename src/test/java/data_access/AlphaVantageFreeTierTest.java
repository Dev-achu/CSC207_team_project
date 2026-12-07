package data_access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import entity.PricePoint;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import use_case.stock_lookup.StockDataException;

/** Tests for Alpha Vantage free-tier pacing, burst vs. quota retry, single-call reuse, and TTLs. */
class AlphaVantageFreeTierTest {
  private static final Instant NOW = Instant.parse("2026-06-10T15:00:00Z");
  private static final String DAILY =
      "{\"Time Series (Daily)\":{"
          + "\"2026-06-10\":{\"4. close\":\"210.00\"},"
          + "\"2026-06-09\":{\"4. close\":\"205.00\"}}}";
  private static final String WEEKLY =
      "{\"Weekly Time Series\":{"
          + "\"2026-06-05\":{\"4. close\":\"208.00\"},"
          + "\"2025-06-06\":{\"4. close\":\"180.00\"}}}";

  @TempDir Path tempDir;

  @Test
  void requestPacerEnforcesMinimumSpacingBetweenLiveCalls() throws Exception {
    MutableClock clock = new MutableClock();
    List<Long> slept = new ArrayList<>();
    AlphaVantageStockDataAccess.RequestPacer pacer =
        new AlphaVantageStockDataAccess.RequestPacer(
            clock,
            Duration.ofMillis(1150),
            millis -> {
              slept.add(millis);
              clock.now = clock.now.plusMillis(millis);
            });

    // First call does not sleep.
    pacer.acquire();
    assertTrue(slept.isEmpty());

    // Immediate back-to-back call sleeps the full 1150 ms.
    pacer.acquire();
    assertEquals(List.of(1150L), slept);

    // Call 400 ms later sleeps the remaining 750 ms.
    clock.now = clock.now.plusMillis(400);
    pacer.acquire();
    assertEquals(List.of(1150L, 750L), slept);

    // Call 2 seconds later needs no sleep.
    clock.now = clock.now.plusSeconds(2);
    pacer.acquire();
    assertEquals(List.of(1150L, 750L), slept);
  }

  @Test
  void burstThrottleUsesShortTwoSecondBackoffEvenWhenMessageMentionsPerDay() throws Exception {
    DatabaseMarketDataCache cache =
        new DatabaseMarketDataCache(new DatabaseConnection(tempDir.resolve("burst.db")));
    MutableClock clock = new MutableClock();
    List<String> calls = new ArrayList<>();
    AlphaVantageStockDataAccess client =
        new AlphaVantageStockDataAccess(
            "test-key",
            clock,
            uri -> {
              calls.add(uri.getQuery());
              if (calls.size() == 1) {
                return "{\"Information\":\"Please consider spreading out your free API requests"
                    + " more sparingly (1 request per second) or lift the 25 requests per day"
                    + " limit.\"}";
              }
              return DAILY;
            },
            cache);

    assertThrows(StockDataException.class, () -> client.lookup("AAPL"));
    assertEquals(1, calls.size());

    // Still inside the 2-second burst cooldown -> blocked locally without sending a request.
    clock.now = clock.now.plusSeconds(1);
    assertThrows(StockDataException.class, () -> client.lookup("AAPL"));
    assertEquals(1, calls.size());

    // After 2 seconds -> immediately allowed again (NOT locked out for 60s or 24h!).
    clock.now = clock.now.plusSeconds(1);
    assertEquals(210.0, client.lookup("AAPL").getSnapshot().getQuote().getClose(), 1e-6);
    assertEquals(2, calls.size());
  }

  @Test
  void getMarketPriceWithDatabaseFetchesDailyOnceAndWarmsAllTabs() throws Exception {
    DatabaseMarketDataCache cache =
        new DatabaseMarketDataCache(new DatabaseConnection(tempDir.resolve("reuse.db")));
    MutableClock clock = new MutableClock();
    List<String> functions = new ArrayList<>();
    AlphaVantageStockDataAccess client =
        new AlphaVantageStockDataAccess(
            "test-key",
            clock,
            uri -> {
              String fn = uri.getQuery().split("&")[0];
              functions.add(fn);
              return DAILY;
            },
            cache);

    // UC2 Dashboard price fetch uses TIME_SERIES_DAILY (1 call).
    var price = client.getMarketPrice("AAPL");
    assertEquals(210.0, price.close, 1e-6);
    assertEquals(List.of("function=TIME_SERIES_DAILY"), functions);

    // UC3 Stock Lookup and UC4 Performance reuse that same cached daily series -> 0 extra calls!
    var lookup = client.lookup("AAPL");
    assertEquals(210.0, lookup.getSnapshot().getQuote().getClose(), 1e-6);
    assertEquals(2, lookup.getSnapshot().getHistory().size());

    List<PricePoint> history =
        client.getPriceHistory("AAPL", LocalDate.of(2026, 6, 9), LocalDate.of(2026, 6, 10));
    assertEquals(2, history.size());
    assertEquals(1, functions.size());

    // Usage count persisted in SQLite survives new cache instances.
    assertEquals(1, cache.apiRequestsSince(NOW.minusSeconds(60)));
  }

  @Test
  void recentlySavedPriceIsNotFlaggedAsOld() throws Exception {
    DatabaseMarketDataCache cache =
        new DatabaseMarketDataCache(new DatabaseConnection(tempDir.resolve("fresh.db")));
    MutableClock clock = new MutableClock();
    List<String> functions = new ArrayList<>();
    AlphaVantageStockDataAccess client =
        new AlphaVantageStockDataAccess(
            "test-key",
            clock,
            uri -> {
              functions.add(uri.getQuery());
              return DAILY;
            },
            cache);

    // Adding a trade checks the ticker first, which saves today's prices.
    client.getMarketPrice("AAPL");
    // The dashboard then values the holding from that saved price: no API call, and no
    // "could not fetch current prices" warning, because the close is from today.
    var price = client.getMarketPrice("AAPL");
    assertEquals(210.0, price.close, 1e-6);
    assertFalse(price.saved);
    assertEquals(1, functions.size());
  }

  @Test
  void weeklyHistoryUsesFiveDayRefreshWindowToSaveDailyQuota() throws Exception {
    DatabaseMarketDataCache cache =
        new DatabaseMarketDataCache(new DatabaseConnection(tempDir.resolve("weekly.db")));
    MutableClock clock = new MutableClock();
    List<String> functions = new ArrayList<>();
    AlphaVantageStockDataAccess client =
        new AlphaVantageStockDataAccess(
            "test-key",
            clock,
            uri -> {
              String fn = uri.getQuery().split("&")[0];
              functions.add(fn);
              return WEEKLY;
            },
            cache);

    LocalDate start = LocalDate.of(2025, 6, 6);
    LocalDate end = LocalDate.of(2026, 6, 5);
    assertEquals(2, client.getPriceHistory("AAPL", start, end).size());
    assertEquals(1, functions.size());

    // After 4 days, weekly data is still fresh -> 0 extra calls.
    clock.now = NOW.plus(Duration.ofDays(4));
    assertEquals(2, client.getPriceHistory("AAPL", start, end).size());
    assertEquals(1, functions.size());

    // After 5 days, weekly data refreshes once.
    clock.now = NOW.plus(Duration.ofDays(5));
    assertEquals(2, client.getPriceHistory("AAPL", start, end).size());
    assertEquals(2, functions.size());
  }

  private static final class MutableClock extends Clock {
    private Instant now = NOW;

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
