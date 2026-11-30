package data_access;

import entity.AssetClass;
import entity.Holding;
import entity.Portfolio;
import entity.Security;
import entity.Transaction;
import entity.TransactionType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import use_case.PortfolioDataAccessException;
import use_case.dashboard.AddTransactionInputData;
import use_case.dashboard.AddTransactionInteractor;
import use_case.dashboard.AddTransactionOutputBoundary;
import use_case.dashboard.AddTransactionOutputData;
import use_case.dashboard.LoadDashboardInputData;
import use_case.dashboard.LoadDashboardInteractor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FilePortfolioRepositoryTest {
    private static final double DELTA = 1e-9;

    private final Security apple = new Security("AAPL", "Apple Inc.", AssetClass.STOCK);
    private final Security bonds = new Security("BND", "Vanguard Total Bond Market ETF", AssetClass.BOND);

    @TempDir
    Path folder;

    private Path file;

    @BeforeEach
    void setUp() {
        file = folder.resolve("portfolios.json");
    }

    private Portfolio ryansPortfolio() {
        Portfolio portfolio = new Portfolio("p1", "ryan", "My Portfolio");
        portfolio.addTransaction(new Transaction("t1", apple, TransactionType.BUY, 10, 100,
                LocalDate.of(2026, 1, 5)));
        portfolio.addTransaction(new Transaction("t2", apple, TransactionType.BUY, 10, 200,
                LocalDate.of(2026, 2, 5)));
        portfolio.addTransaction(new Transaction("t3", bonds, TransactionType.BUY, 20, 50,
                LocalDate.of(2026, 3, 5)));
        return portfolio;
    }

    @Test
    void missingFileMeansNoPortfoliosYet() {
        FilePortfolioRepository repository = new FilePortfolioRepository(file);

        assertNull(repository.findByOwner("ryan"));
        assertFalse(Files.exists(file));
    }

    @Test
    void savedPortfolioIsStillThereAfterRestart() {
        new FilePortfolioRepository(file).save(ryansPortfolio());

        // A brand-new repository reads only from the file, like reopening the app.
        Portfolio loaded = new FilePortfolioRepository(file).findByOwner("ryan");

        assertNotNull(loaded);
        assertEquals("p1", loaded.getId());
        assertEquals("My Portfolio", loaded.getName());
        assertEquals(3, loaded.getTransactions().size());
        Transaction first = loaded.getTransactions().get(0);
        assertEquals("t1", first.getId());
        assertEquals(TransactionType.BUY, first.getType());
        assertEquals(LocalDate.of(2026, 1, 5), first.getDate());
        assertEquals("Apple Inc.", first.getSecurity().getName());
        assertEquals(AssetClass.STOCK, first.getSecurity().getAssetClass());
    }

    @Test
    void holdingsAreRebuiltFromTransactions() {
        new FilePortfolioRepository(file).save(ryansPortfolio());

        Portfolio loaded = new FilePortfolioRepository(file).findByOwner("ryan");

        assertEquals(20, loaded.getQuantityOwned("AAPL"), DELTA);
        assertEquals(20, loaded.getQuantityOwned("BND"), DELTA);
        Holding appleHolding = loaded.getHoldings().get(0);
        assertEquals(150, appleHolding.getAverageCost(), DELTA);
    }

    @Test
    void sellsAreReplayedInOrder() {
        Portfolio portfolio = ryansPortfolio();
        portfolio.addTransaction(new Transaction("t4", apple, TransactionType.SELL, 5, 210,
                LocalDate.of(2026, 4, 5)));
        portfolio.addTransaction(new Transaction("t5", bonds, TransactionType.SELL, 20, 52,
                LocalDate.of(2026, 4, 6)));
        new FilePortfolioRepository(file).save(portfolio);

        Portfolio loaded = new FilePortfolioRepository(file).findByOwner("ryan");

        assertEquals(15, loaded.getQuantityOwned("AAPL"), DELTA);
        assertEquals(0, loaded.getQuantityOwned("BND"), DELTA);
        assertEquals(1, loaded.getHoldings().size());
        assertEquals(5, loaded.getTransactions().size());
    }

    @Test
    void differentOwnersAreKeptApart() {
        FilePortfolioRepository repository = new FilePortfolioRepository(file);
        repository.save(ryansPortfolio());
        Portfolio diegos = new Portfolio("p2", "diego", "Diego's");
        diegos.addTransaction(new Transaction("d1", bonds, TransactionType.BUY, 3, 70,
                LocalDate.of(2026, 5, 1)));
        repository.save(diegos);

        FilePortfolioRepository reopened = new FilePortfolioRepository(file);

        assertEquals(20, reopened.findByOwner("ryan").getQuantityOwned("AAPL"), DELTA);
        assertEquals(3, reopened.findByOwner("diego").getQuantityOwned("BND"), DELTA);
        assertEquals(0, reopened.findByOwner("diego").getQuantityOwned("AAPL"), DELTA);
    }

    @Test
    void savingAgainReplacesTheOldVersion() {
        FilePortfolioRepository repository = new FilePortfolioRepository(file);
        Portfolio portfolio = ryansPortfolio();
        repository.save(portfolio);
        portfolio.addTransaction(new Transaction("t4", apple, TransactionType.BUY, 1, 190,
                LocalDate.of(2026, 6, 1)));
        repository.save(portfolio);

        Portfolio loaded = new FilePortfolioRepository(file).findByOwner("ryan");

        assertEquals(4, loaded.getTransactions().size());
        assertEquals(21, loaded.getQuantityOwned("AAPL"), DELTA);
    }

    @Test
    void fileIsReadableJsonWithNoTempFileLeftBehind() throws IOException {
        new FilePortfolioRepository(file).save(ryansPortfolio());

        String json = Files.readString(file, StandardCharsets.UTF_8);

        assertTrue(json.contains("\"ownerUsername\": \"ryan\""));
        assertTrue(json.contains("\"ticker\": \"AAPL\""));
        assertTrue(json.contains("\"date\": \"2026-01-05\""));
        assertFalse(Files.exists(folder.resolve("portfolios.json.tmp")));
    }

    @Test
    void corruptedFileIsReportedNotIgnored() throws IOException {
        Files.writeString(file, "this is not json", StandardCharsets.UTF_8);

        FilePortfolioRepository repository = new FilePortfolioRepository(file);

        assertThrows(PortfolioDataAccessException.class, () -> repository.findByOwner("ryan"));
    }

    @Test
    void transactionWithMissingFieldIsReported() throws IOException {
        Files.writeString(file, "[{\"id\":\"p1\",\"ownerUsername\":\"ryan\",\"name\":\"x\","
                + "\"transactions\":[{\"id\":\"t1\",\"ticker\":\"AAPL\",\"assetClass\":\"STOCK\","
                + "\"quantity\":1,\"price\":10,\"date\":\"2026-01-01\"}]}]", StandardCharsets.UTF_8);

        FilePortfolioRepository repository = new FilePortfolioRepository(file);

        assertThrows(PortfolioDataAccessException.class, () -> repository.findByOwner("ryan"));
    }

    @Test
    void failedSaveIsReportedAndLeavesTheOldFile() throws IOException {
        FilePortfolioRepository repository = new FilePortfolioRepository(file);
        Portfolio portfolio = ryansPortfolio();
        repository.save(portfolio);

        // Make the next save fail: a folder with the temp file's name blocks writing it.
        Files.createDirectory(folder.resolve("portfolios.json.tmp"));
        portfolio.addTransaction(new Transaction("t4", apple, TransactionType.BUY, 1, 190,
                LocalDate.of(2026, 6, 1)));

        assertThrows(PortfolioDataAccessException.class, () -> repository.save(portfolio));
        // The same repository now matches what is really saved: the version without t4.
        assertEquals(3, repository.findByOwner("ryan").getTransactions().size());
    }

    @Test
    void portfolioSurvivesRestartThroughTheUseCases() {
        // Session 1: add a trade through the real interactor, saved to the file.
        RecordingPresenter first = new RecordingPresenter();
        new AddTransactionInteractor(new FilePortfolioRepository(file), new DemoStockDataAccess(), first)
                .execute(new AddTransactionInputData("ryan", "AAPL", TransactionType.BUY, 10, 150,
                        LocalDate.of(2026, 11, 20)));
        assertNull(first.failMessage);

        // Session 2: a fresh repository, as if the app was closed and reopened.
        RecordingPresenter second = new RecordingPresenter();
        new LoadDashboardInteractor(new FilePortfolioRepository(file), new DemoStockDataAccess(), second)
                .execute(new LoadDashboardInputData("ryan"));

        // Demo price for AAPL is $190: 10 * 190 = 1900.
        assertEquals(1900, second.successData.getTotalValue(), DELTA);
        assertEquals(1, second.successData.getHoldings().size());
    }

    /** Remembers what an interactor sent, so tests can check it. */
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
}
