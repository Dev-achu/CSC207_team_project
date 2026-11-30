package data_access;

import entity.PricePoint;
import entity.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import use_case.stock_lookup.StockDataException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/** Exercises persistent market data against an actual temporary SQLite database. */
class DatabaseMarketDataCacheTest {
    private static final LocalDate DAY = LocalDate.of(2026, 1, 5);
    private static final Instant NOW = Instant.parse("2026-01-06T15:00:00Z");
    private static final String DAILY = "{\"Time Series (Daily)\":{\"2026-01-05\":{\"4. close\":\"195.25\"}}}";
    private static final String OVERVIEW = "{\"Name\":\"Apple\",\"PERatio\":\"24\"}";

    @TempDir
    Path directory;

    @Test
    void lookupPersistsClosesAndFundamentalsForTheOtherUseCasesAndAReopen() throws Exception {
        Path file = directory.resolve("market.db");
        List<String> requests = new ArrayList<>();
        AlphaVantageStockDataAccess online = new AlphaVantageStockDataAccess("test", new MutableClock(), uri -> {
            String function = uri.getQuery().split("&")[0];
            requests.add(function);
            return function.endsWith("OVERVIEW") ? OVERVIEW : DAILY;
        }, new DatabaseMarketDataCache(new DatabaseConnection(file)));

        assertEquals(DAY, online.lookup("AAPL").getSnapshot().getQuote().getDate());
        assertEquals(195.25, online.getMarketPrice("AAPL").close);
        assertEquals(List.of("function=TIME_SERIES_DAILY", "function=OVERVIEW"), requests);

        AlphaVantageStockDataAccess offline = new AlphaVantageStockDataAccess("", new MutableClock(),
                uri -> fail("Offline lookup must never send a request"), new DatabaseMarketDataCache(new DatabaseConnection(file)));
        var lookup = offline.lookup("AAPL");
        assertFalse(lookup.isDemoData());
        assertEquals("Apple", java.util.Objects.requireNonNull(offline.findSecurity("AAPL")).getName());
        assertEquals(24.0, lookup.getSnapshot().getMetrics().getPriceToEarnings().orElseThrow());
        assertTrue(lookup.getSourceNotice().contains("saved closing prices"));
        assertTrue(offline.getMarketPrice("AAPL").saved);
        assertEquals(195.25, offline.getPriceHistory("AAPL", DAY, DAY).get(0).getClose());
        assertThrows(StockDataException.class, () -> offline.lookup("MSFT"));
    }

    @Test
    void quotaFailureUsesSavedDataAndStopsRequestsUntilRetryWindowEnds() throws Exception {
        DatabaseMarketDataCache cache = cache();
        cache.savePrices("AAPL", DatabaseMarketDataCache.DAILY, DatabaseMarketDataCache.ALPHA_VANTAGE,
                NOW.minusSeconds(100_000), List.of(new PricePoint(DAY, 179)));
        MutableClock clock = new MutableClock();
        List<String> requests = new ArrayList<>();
        AlphaVantageStockDataAccess client = new AlphaVantageStockDataAccess("test", clock, uri -> {
            requests.add(uri.getQuery().split("&")[0]);
            return requests.size() == 1
                    ? "{\"Information\":\"Our standard API rate limit is 25 requests per day.\"}"
                    : uri.getQuery().contains("OVERVIEW") ? OVERVIEW : DAILY;
        }, cache);
        var saved = client.lookup("AAPL");
        assertEquals(179, saved.getSnapshot().getQuote().getClose());
        assertTrue(saved.getSourceNotice().contains("daily request limit"));
        assertThrows(StockDataException.class, () -> client.lookup("MSFT"));
        assertEquals(1, requests.size());

        clock.now = NOW.plusSeconds(86_400);
        assertEquals(195.25, client.lookup("AAPL").getSnapshot().getQuote().getClose());
        assertEquals(3, requests.size());
    }

    @Test
    void importCanonicalizesTorontoTickersAndRejectsInvalidInputBeforeWriting() throws Exception {
        DatabaseMarketDataCache cache = cache();
        Path tsv = directory.resolve("observations.tsv");
        String header = "ticker\ttrading_date\tclose\tretrieved_at\n";
        String valid = "XIU.TO\t2026-01-05\t40.5\t2026-01-06T00:00:00Z\n";
        Files.writeString(tsv, header + valid + "SPY\t2026-01-05\tNaN\t2026-01-06T00:00:00Z\n");
        assertThrows(IOException.class, () -> MarketHistoryImport.importFile(cache, "Authorized fixture", tsv));
        assertEquals("", cache.importSource("XIU.TRT"));
        Files.writeString(tsv, header + valid);
        assertEquals(1, MarketHistoryImport.importFile(cache, "Authorized fixture", tsv));
        assertEquals(1, MarketHistoryImport.importFile(cache, "Authorized fixture", tsv));
        assertEquals(1, cache.prices("XIU.TRT", "daily", "Authorized fixture", DAY, DAY).size());
        AlphaVantageStockDataAccess offline = new AlphaVantageStockDataAccess("", new MutableClock(),
                uri -> fail("Imported quotes work offline"), cache);
        assertEquals(40.5, offline.lookup("XIU").getSnapshot().getQuote().getClose());
        assertEquals(40.5, offline.getBenchmarkSeries("XIU.TO", DAY, DAY).getSeries().get(0).getClose());
    }

    @Test
    void databaseKeepsNewerObservationsAndExistingAccountTables() throws Exception {
        DatabaseConnection connection = new DatabaseConnection(directory.resolve("existing.db"));
        DatabaseUserRepository users = new DatabaseUserRepository(connection);
        users.save(new User("alice-id", "alice", "stored-password"));
        DatabaseMarketDataCache cache = new DatabaseMarketDataCache(connection);
        String provider = DatabaseMarketDataCache.ALPHA_VANTAGE;
        cache.savePrices("AAPL", DatabaseMarketDataCache.DAILY, provider, NOW,
                List.of(new PricePoint(DAY, 195)));
        cache.savePrices("AAPL", DatabaseMarketDataCache.DAILY, provider, NOW.minusSeconds(1),
                List.of(new PricePoint(DAY, 1), new PricePoint(DAY.minusDays(3), 191)));

        var saved = cache.prices("AAPL", DatabaseMarketDataCache.DAILY, provider, DAY.minusDays(3), DAY);
        assertEquals(List.of(191.0, 195.0), List.of(saved.get(0).getClose(), saved.get(1).getClose()));
        assertEquals("alice-id", new DatabaseUserRepository(connection).findByUsername("alice").getId());
    }

    @Test
    void normalConfigurationHasNoSyntheticFallbackWhenTheCacheIsEmpty() {
        AlphaVantageStockDataAccess offline = new AlphaVantageStockDataAccess("", new MutableClock(),
                uri -> fail("No key means no request"), cache());
        FallbackStockDataAccess normal = new FallbackStockDataAccess(offline, null, null, null);
        assertThrows(StockDataException.class, () -> normal.lookup("AAPL"));
        assertTrue(normal.getPriceHistory("AAPL", DAY, DAY).isEmpty());
        assertThrows(use_case.dashboard.PriceUnavailableException.class, () -> normal.getMarketPrice("AAPL"));
    }

    @Test
    void savedQuoteStillDisplaysWhenDailyChartDataIsUnavailable() throws Exception {
        DatabaseMarketDataCache cache = cache();
        cache.savePrices("ZAG.TRT", DatabaseMarketDataCache.QUOTE, DatabaseMarketDataCache.ALPHA_VANTAGE,
                NOW, List.of(new PricePoint(DAY, 13)));
        AlphaVantageStockDataAccess offline = new AlphaVantageStockDataAccess("", new MutableClock(),
                uri -> fail("Saved quotes work offline"), cache);

        var result = offline.lookup("ZAG.TO");
        assertEquals(13, result.getSnapshot().getQuote().getClose());
        assertEquals(entity.AssetClass.BOND, result.getSnapshot().getQuote().getSecurity().getAssetClass());
        assertTrue(result.getSnapshot().getHistory().isEmpty());
        assertTrue(result.getSourceNotice().contains("saved closing prices"));
    }

    /** Imports Yahoo's Close rather than Adj Close and verifies the data can be looked up offline. */
    @Test
    void yahooCsvImportsTorontoClosingPricesAndPreservesTheirSource() throws Exception {
        Path file = directory.resolve("XIU.TO.csv");
        Files.writeString(file, "\uFEFFDate,Open,High,Low,Close,Adj Close,Volume\n"
                + "2026-01-05,39,41,39,40.5,38.25,10000\n"
                + "2026-01-06,null,null,null,null,null,null\n");
        Path databaseFile = directory.resolve("yahoo.db");
        String[] arguments = {databaseFile.toString(), "--yahoo-csv", "XIU.TO", file.toString(), NOW.toString()};
        MarketHistoryImport.main(arguments);
        MarketHistoryImport.main(arguments);
        DatabaseMarketDataCache cache = new DatabaseMarketDataCache(new DatabaseConnection(databaseFile));
        var offline = new AlphaVantageStockDataAccess("", new MutableClock(),
                uri -> fail("Yahoo Finance CSV data works without any requests"), cache);

        var lookup = offline.lookup("XIU.TRT");
        assertEquals(DAY, lookup.getSnapshot().getQuote().getDate());
        assertEquals(40.5, lookup.getSnapshot().getQuote().getClose());
        assertEquals(1, lookup.getSnapshot().getHistory().size());
        assertTrue(lookup.getSourceNotice().contains("Yahoo Finance"));
    }

    /** Rejects a conflicting file without saving its otherwise valid rows. */
    @Test
    void yahooCsvRejectsConflictingObservationsBeforeSaving() throws Exception {
        Path file = directory.resolve("BRK-B.csv");
        Files.writeString(file, "Date,Close,Adj Close\n2026-01-05,500,490\n2026-01-05,501,490\n");
        DatabaseMarketDataCache cache = cache();
        assertThrows(IOException.class, () -> MarketHistoryImport.importYahooCsv(cache, "BRK-B", file, NOW));
        assertEquals("", cache.importSource("BRK.B"));
    }

    private DatabaseMarketDataCache cache() {
        return new DatabaseMarketDataCache(new DatabaseConnection(directory.resolve("market.db")));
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
