package data_access;

import entity.Benchmark;
import entity.PricePoint;
import org.junit.jupiter.api.Test;
import use_case.stock_lookup.StockDataException;
import use_case.stock_lookup.StockLookupDataAccessInterface;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DemoStockDataAccessTest {
    private static final double DELTA = 1e-9;
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 20);
    private final DemoStockDataAccess data = new DemoStockDataAccess(TODAY);

    @Test
    void historyEndsAtTodaysDemoPrice() throws Exception {
        assertEquals(data.getCurrentPrice("AAPL"), data.priceOn("AAPL", TODAY), DELTA);
    }

    @Test
    void historyIsWeeklyAndIncludesBothEnds() {
        LocalDate start = TODAY.minusDays(30);

        List<PricePoint> history = data.getPriceHistory("AAPL", start, TODAY);

        assertEquals(start, history.get(0).getDate());
        assertEquals(start.plusDays(7), history.get(1).getDate());
        assertEquals(TODAY, history.get(history.size() - 1).getDate());
        assertEquals("AAPL", history.get(0).getSecurity().getTicker());
    }

    @Test
    void sameDateAlwaysGivesSamePrice() {
        LocalDate date = LocalDate.of(2025, 3, 14);

        assertEquals(data.priceOn("GLD", date), new DemoStockDataAccess(TODAY).priceOn("GLD", date), DELTA);
    }

    @Test
    void benchmarksHaveReadableNames() {
        Benchmark sp500 = data.getBenchmarkSeries("SPY", TODAY.minusYears(1), TODAY);
        Benchmark tsx = data.getBenchmarkSeries("XIU", TODAY.minusYears(1), TODAY);

        assertEquals("S&P 500", sp500.getName());
        assertEquals("S&P/TSX 60", tsx.getName());
        assertTrue(sp500.hasDataInRange(TODAY.minusYears(1), TODAY));
    }

    @Test
    void unknownSymbolsGiveNoData() {
        assertNull(data.getBenchmarkSeries("NOPE", TODAY.minusYears(1), TODAY));
        assertTrue(data.getPriceHistory("NOPE", TODAY.minusYears(1), TODAY).isEmpty());
    }

    @Test
    void demoInflationRisesAboutTwoAndAHalfPercentAYear() {
        Benchmark cpi = new DemoInflationDataGateway(TODAY).getCpiSeries(TODAY.minusYears(1), TODAY);

        double yearly = cpi.getTotalReturn(TODAY.minusYears(1), TODAY);

        assertTrue(yearly > 0.02 && yearly < 0.03, "Inflation was " + yearly);
    }

    @Test
    void lookupReturnsSnapshotForKnownSecuritiesAndThrowsForUnknown() throws Exception {
        StockLookupDataAccessInterface.Result apple = data.lookup(" aapl ");
        assertEquals("Apple Inc.", apple.getSnapshot().getQuote().getSecurity().getName());
        assertEquals(190.0, apple.getSnapshot().getQuote().getClose(), DELTA);
        assertTrue(apple.getSnapshot().getMetrics().getPriceToEarnings().isPresent());
        assertFalse(apple.getSnapshot().getHistory().isEmpty());

        StockLookupDataAccessInterface.Result bond = data.lookup("BND");
        assertFalse(bond.getSnapshot().getMetrics().getPriceToEarnings().isPresent());
        assertEquals("Fundamentals are unavailable.", bond.getFundamentalsWarning());

        assertThrows(StockDataException.class, () -> data.lookup("UNKNOWN"));
    }
}
