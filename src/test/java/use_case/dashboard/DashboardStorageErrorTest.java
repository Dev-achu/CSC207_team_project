package use_case.dashboard;

import entity.AssetClass;
import entity.Portfolio;
import entity.Security;
import entity.TransactionType;
import org.junit.jupiter.api.Test;
import use_case.PortfolioDataAccessException;
import use_case.PortfolioRepository;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * When the portfolio file cannot be read or written, the dashboard interactors
 * show an error message instead of letting the app crash.
 */
class DashboardStorageErrorTest {
    private static final LocalDate DATE = LocalDate.of(2026, 11, 20);

    /** A repository whose reads or writes can be made to fail. */
    private static class BrokenRepository implements PortfolioRepository {
        private final boolean failReads;
        private final boolean failWrites;

        BrokenRepository(boolean failReads, boolean failWrites) {
            this.failReads = failReads;
            this.failWrites = failWrites;
        }

        @Override
        public Portfolio findByOwner(String username) {
            if (failReads) {
                throw new PortfolioDataAccessException("disk unreadable");
            }
            return null;
        }

        @Override
        public void save(Portfolio portfolio) {
            if (failWrites) {
                throw new PortfolioDataAccessException("disk full");
            }
        }
    }

    /** Knows one ticker, always priced at $100. */
    private static class OneStock implements DashboardStockDataAccessInterface {
        @Override
        public Security findSecurity(String ticker) {
            return "AAPL".equals(ticker) ? new Security("AAPL", "Apple Inc.", AssetClass.STOCK) : null;
        }

        @Override
        public double getCurrentPrice(String ticker) {
            return 100;
        }
    }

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

    private RecordingPresenter addTrade(PortfolioRepository repository) {
        RecordingPresenter presenter = new RecordingPresenter();
        new AddTransactionInteractor(repository, new OneStock(), presenter)
                .execute(new AddTransactionInputData("ryan", "AAPL", TransactionType.BUY, 1, 100, DATE));
        return presenter;
    }

    @Test
    void unreadableFileWhenAddingShowsError() {
        RecordingPresenter presenter = addTrade(new BrokenRepository(true, false));

        assertNull(presenter.successData);
        assertEquals("Could not load your portfolio. Please try again.", presenter.failMessage);
    }

    @Test
    void failedSaveShowsError() {
        RecordingPresenter presenter = addTrade(new BrokenRepository(false, true));

        assertNull(presenter.successData);
        assertEquals("Could not save this transaction. Please try again.", presenter.failMessage);
    }

    @Test
    void unreadableFileWhenLoadingShowsError() {
        RecordingPresenter presenter = new RecordingPresenter();
        new LoadDashboardInteractor(new BrokenRepository(true, false), new OneStock(), presenter)
                .execute(new LoadDashboardInputData("ryan"));

        assertNull(presenter.successData);
        assertEquals("Could not load your portfolio. Please try again.", presenter.failMessage);
    }
}
