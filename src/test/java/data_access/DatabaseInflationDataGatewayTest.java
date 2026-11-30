package data_access;

import entity.Benchmark;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests real CPI series loading from SQLite and Alpha Vantage. */
class DatabaseInflationDataGatewayTest {
    private static final double DELTA = 1e-6;

    @TempDir
    Path folder;

    @Test
    void seedsRealHistoricalBlsCpiSeriesOnFirstUse() {
        DatabaseInflationDataGateway gateway = new DatabaseInflationDataGateway(folder.resolve("cpi.db"));
        LocalDate start = LocalDate.of(2023, 1, 1);
        LocalDate end = LocalDate.of(2024, 12, 1);

        Benchmark cpi = gateway.getCpiSeries(start, end);

        assertNotNull(cpi);
        assertEquals("CPI", cpi.getName());
        assertEquals("CPI", cpi.getSymbol());
        assertEquals(24, cpi.getSeries().size());
        assertEquals(299.170, cpi.getSeries().get(0).getClose(), DELTA);
        assertEquals(315.605, cpi.getSeries().get(23).getClose(), DELTA);
        assertTrue(cpi.getTotalReturn(start, end) > 0.05);
    }

    @Test
    void customCpiPointsCanBeSavedUpdatedAndCleared() {
        DatabaseConnection connection = new DatabaseConnection(folder.resolve("custom_cpi.db"));
        DatabaseInflationDataGateway gateway = new DatabaseInflationDataGateway(connection, false);
        LocalDate jan = LocalDate.of(2026, 1, 1);
        LocalDate feb = LocalDate.of(2026, 2, 1);

        assertNull(gateway.getCpiSeries(jan, feb));

        gateway.saveCpiPoint(jan, 320.0);
        gateway.saveCpiPoint(feb, 323.2);
        gateway.saveCpiPoint(feb, 326.4);

        Benchmark cpi = gateway.getCpiSeries(jan, feb);
        assertNotNull(cpi);
        assertEquals(2, cpi.getSeries().size());
        assertEquals(0.02, cpi.getTotalReturn(jan, feb), DELTA);

        gateway.clear();
        assertNull(gateway.getCpiSeries(jan, feb));
    }

    @Test
    void invalidOrOutOfBoundsDateRangeReturnsNull() {
        DatabaseInflationDataGateway gateway = new DatabaseInflationDataGateway(folder.resolve("cpi.db"));

        assertNull(gateway.getCpiSeries(null, LocalDate.of(2024, 6, 1)));
        assertNull(gateway.getCpiSeries(LocalDate.of(2024, 6, 1), null));
        assertNull(gateway.getCpiSeries(LocalDate.of(2024, 6, 1), LocalDate.of(2024, 1, 1)));
        assertNull(gateway.getCpiSeries(LocalDate.of(1990, 1, 1), LocalDate.of(1990, 12, 1)));
    }

    @Test
    void alphaVantageCpiEndpointParsesMonthlyDataAndSkipsMissingDots() {
        String cpiJson = "{\"name\":\"Consumer Price Index for all Urban Consumers\","
                + "\"interval\":\"monthly\",\"unit\":\"index 1982-1984=100\","
                + "\"data\":["
                + "{\"date\":\"2025-02-01\",\"value\":\"319.082\"},"
                + "{\"date\":\"2025-01-15\",\"value\":\".\"},"
                + "{\"date\":\"2025-01-01\",\"value\":\"317.671\"}"
                + "]}";
        AlphaVantageStockDataAccess dataAccess = new AlphaVantageStockDataAccess(
                "test-key", Clock.systemUTC(), uri -> cpiJson);

        Benchmark cpi = dataAccess.getCpiSeries(
                LocalDate.of(2025, 1, 1), LocalDate.of(2025, 2, 1));

        assertNotNull(cpi);
        assertEquals(2, cpi.getSeries().size());
        assertEquals(317.671, cpi.getSeries().get(0).getClose(), DELTA);
        assertEquals(319.082, cpi.getSeries().get(1).getClose(), DELTA);
    }
}
