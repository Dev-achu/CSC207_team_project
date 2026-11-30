package use_case.dashboard;

import data_access.InMemoryPortfolioRepository;
import entity.AssetClass;
import entity.Portfolio;
import entity.Security;
import entity.Transaction;
import entity.TransactionType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoadDashboardInteractorTest {
    private static final double DELTA = 1e-9;
    private static final LocalDate DATE = LocalDate.of(2026, 11, 20);

    private final Security apple = new Security("AAPL", "Apple Inc.", AssetClass.STOCK);
    private final Security bonds = new Security("BND", "Vanguard Total Bond Market ETF", AssetClass.BOND);
    private InMemoryPortfolioRepository repository;
    private StubPrices prices;

    /** Fake current prices, so the test never calls a real API. */
    private static class StubPrices implements DashboardStockDataAccessInterface {
        private final Map<String, Double> current = new HashMap<>();
        private final Set<String> failing = new HashSet<>();

        @Override
        public Security findSecurity(String ticker) {
            return null;
        }

        @Override
        public double getCurrentPrice(String ticker) throws PriceUnavailableException {
            if (failing.contains(ticker)) {
                throw new PriceUnavailableException("API down");
            }
            return current.get(ticker);
        }
    }

    /** Remembers what the interactor sent, so tests can check it. */
    private static class RecordingPresenter implements AddTransactionOutputBoundary {
        AddTransactionOutputData successData;
        String failMessage;

        @Override
        public void prepareSuccessView(AddTransactionOutputData outputData) {
            successData = outputData;
        }

        @Override
        public void prepareFailView(String errorMessage) {
            failMessage = errorMessage;
        }
    }

    @BeforeEach
    void setUp() {
        repository = new InMemoryPortfolioRepository();
        prices = new StubPrices();
        prices.current.put("AAPL", 150.0);
        prices.current.put("BND", 50.0);
    }

    private RecordingPresenter load(String username) {
        RecordingPresenter presenter = new RecordingPresenter();
        new LoadDashboardInteractor(repository, prices, presenter)
                .execute(new LoadDashboardInputData(username));
        return presenter;
    }

    private void savePortfolio() {
        Portfolio portfolio = new Portfolio("p1", "ryan", "My Portfolio");
        portfolio.addTransaction(new Transaction("t1", apple, TransactionType.BUY, 10, 100, DATE));
        portfolio.addTransaction(new Transaction("t2", bonds, TransactionType.BUY, 20, 50, DATE));
        repository.save(portfolio);
    }

    @Test
    void existingPortfolioIsValuedAtCurrentPrices() {
        savePortfolio();

        RecordingPresenter presenter = load("ryan");

        assertNull(presenter.failMessage);
        assertEquals(2500, presenter.successData.getTotalValue(), DELTA);
        assertEquals(0.6, presenter.successData.getAllocation().get("STOCK"), DELTA);
        assertEquals(0.4, presenter.successData.getAllocation().get("BOND"), DELTA);
        assertEquals(2, presenter.successData.getHoldings().size());
        assertTrue(presenter.successData.getStalePriceTickers().isEmpty());
    }

    @Test
    void loadingDoesNotChangeThePortfolio() {
        savePortfolio();

        load("ryan");

        assertEquals(2, repository.findByOwner("ryan").getTransactions().size());
    }

    @Test
    void userWithoutPortfolioGetsEmptyDashboard() {
        RecordingPresenter presenter = load("newuser");

        assertNull(presenter.failMessage);
        assertEquals(0, presenter.successData.getTotalValue(), DELTA);
        assertTrue(presenter.successData.getAllocation().isEmpty());
        assertTrue(presenter.successData.getHoldings().isEmpty());
    }

    @Test
    void priceFailureFallsBackToLastTradedPrice() {
        savePortfolio();
        prices.failing.add("AAPL");

        RecordingPresenter presenter = load("ryan");

        // AAPL valued at its last trade price of $100: 10 * 100 + 20 * 50 = 2000.
        assertEquals(2000, presenter.successData.getTotalValue(), DELTA);
        assertEquals("AAPL", presenter.successData.getStalePriceTickers().get(0));
    }

    @Test
    void missingUsernameFails() {
        RecordingPresenter presenter = load("  ");

        assertNull(presenter.successData);
        assertEquals("Please log in to see your dashboard.", presenter.failMessage);
    }
}
