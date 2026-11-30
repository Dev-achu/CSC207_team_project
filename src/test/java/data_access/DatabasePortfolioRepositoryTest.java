package data_access;

import entity.AssetClass;
import entity.Portfolio;
import entity.Security;
import entity.Transaction;
import entity.TransactionType;
import entity.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import use_case.PortfolioDataAccessException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Tests saving and loading portfolios with {@link DatabasePortfolioRepository}. */
class DatabasePortfolioRepositoryTest {
    private static final double DELTA = 1e-9;
    private static final Security APPLE = new Security("AAPL", "Apple Inc.", AssetClass.STOCK);
    private static final Security BONDS = new Security("BND", "Vanguard Total Bond Market ETF", AssetClass.BOND);

    @TempDir
    Path folder;

    @Test
    void emptyDatabaseReturnsNull() {
        DatabasePortfolioRepository repository = new DatabasePortfolioRepository(folder.resolve("portfolio.db"));

        assertNull(repository.findByOwner("alice"));
        assertNull(repository.findByOwner(null));
        assertNull(repository.findByOwner("   "));
    }

    @Test
    void savedEmptyPortfolioCanBeLoaded() {
        Path dbFile = folder.resolve("portfolio.db");
        DatabasePortfolioRepository repository = new DatabasePortfolioRepository(dbFile);
        Portfolio empty = new Portfolio("p1", "alice", "Alice Portfolio");

        repository.save(empty);

        Portfolio loaded = new DatabasePortfolioRepository(dbFile).findByOwner("alice");
        assertNotNull(loaded);
        assertEquals("p1", loaded.getId());
        assertEquals("alice", loaded.getOwnerUsername());
        assertEquals("Alice Portfolio", loaded.getName());
        assertEquals(0, loaded.getTransactions().size());
        assertEquals(0, loaded.getHoldings().size());
    }

    @Test
    void portfolioTransactionsAndHoldingsSurviveRestartInOrder() {
        Path dbFile = folder.resolve("portfolio.db");
        Portfolio portfolio = new Portfolio("p1", "alice", "Growth Portfolio");
        LocalDate jan5 = LocalDate.of(2026, 1, 5);
        LocalDate jan10 = LocalDate.of(2026, 1, 10);

        portfolio.addTransaction(new Transaction("t1", APPLE, TransactionType.BUY, 10, 100.0, jan5));
        portfolio.addTransaction(new Transaction("t2", APPLE, TransactionType.BUY, 10, 200.0, jan5));
        portfolio.addTransaction(new Transaction("t3", APPLE, TransactionType.SELL, 5, 220.0, jan10));
        portfolio.addTransaction(new Transaction("t4", BONDS, TransactionType.BUY, 20, 50.0, jan10));

        new DatabasePortfolioRepository(dbFile).save(portfolio);

        Portfolio loaded = new DatabasePortfolioRepository(dbFile).findByOwner("alice");
        assertNotNull(loaded);
        assertEquals("p1", loaded.getId());
        assertEquals("alice", loaded.getOwnerUsername());
        assertEquals("Growth Portfolio", loaded.getName());
        assertEquals(4, loaded.getTransactions().size());
        assertEquals("t1", loaded.getTransactions().get(0).getId());
        assertEquals("t2", loaded.getTransactions().get(1).getId());
        assertEquals("t3", loaded.getTransactions().get(2).getId());
        assertEquals("t4", loaded.getTransactions().get(3).getId());

        assertEquals(15.0, loaded.getQuantityOwned("AAPL"), DELTA);
        assertEquals(20.0, loaded.getQuantityOwned("BND"), DELTA);
        assertEquals(220.0, loaded.getLastTradePrice("AAPL"), DELTA);
        assertEquals(50.0, loaded.getLastTradePrice("BND"), DELTA);
        assertEquals(4000.0, loaded.getTotalValue(Map.of("AAPL", 200.0, "BND", 50.0)), DELTA);
    }

    @Test
    void savingSameOwnerReplacesEarlierPortfolioAndTransactions() {
        Path dbFile = folder.resolve("portfolio.db");
        DatabasePortfolioRepository repository = new DatabasePortfolioRepository(dbFile);

        Portfolio first = new Portfolio("p1", "alice", "First");
        first.addTransaction(new Transaction("t1", APPLE, TransactionType.BUY, 10, 100.0, LocalDate.of(2026, 1, 5)));
        repository.save(first);

        Portfolio second = new Portfolio("p2", "alice", "Second");
        second.addTransaction(new Transaction("t2", BONDS, TransactionType.BUY, 5, 80.0, LocalDate.of(2026, 2, 1)));
        repository.save(second);

        Portfolio loaded = repository.findByOwner("alice");
        assertNotNull(loaded);
        assertEquals("p2", loaded.getId());
        assertEquals("Second", loaded.getName());
        assertEquals(1, loaded.getTransactions().size());
        assertEquals(0.0, loaded.getQuantityOwned("AAPL"), DELTA);
        assertEquals(5.0, loaded.getQuantityOwned("BND"), DELTA);
    }

    @Test
    void userAndPortfolioRepositoriesShareSingleDatabaseConnection() {
        DatabaseConnection shared = new DatabaseConnection(folder.resolve("shared.db"));
        DatabaseUserRepository users = new DatabaseUserRepository(shared);
        DatabasePortfolioRepository portfolios = new DatabasePortfolioRepository(shared);

        users.save(new User("u1", "alice", "hashed-pw"));
        Portfolio portfolio = new Portfolio("p1", "alice", "Shared DB Portfolio");
        portfolio.addTransaction(new Transaction("t1", APPLE, TransactionType.BUY, 4, 150.0, LocalDate.of(2026, 3, 1)));
        portfolios.save(portfolio);

        assertNotNull(users.findByUsername("alice"));
        Portfolio loaded = portfolios.findByOwner("alice");
        assertNotNull(loaded);
        assertEquals(4.0, loaded.getQuantityOwned("AAPL"), DELTA);
    }

    @Test
    void invalidOrNullPortfolioThrowsPortfolioDataAccessException() {
        DatabasePortfolioRepository repository = new DatabasePortfolioRepository(folder.resolve("portfolio.db"));

        assertThrows(PortfolioDataAccessException.class, () -> repository.save(null));
        assertThrows(PortfolioDataAccessException.class,
                () -> repository.save(new Portfolio("", "alice", "My Portfolio")));
        assertThrows(PortfolioDataAccessException.class,
                () -> repository.save(new Portfolio("p1", "   ", "My Portfolio")));
    }

    @Test
    void corruptDatabaseFileThrowsPortfolioDataAccessException() throws Exception {
        Path dbFile = folder.resolve("corrupt.db");
        Files.writeString(dbFile, "not a sqlite database");
        DatabasePortfolioRepository repository = new DatabasePortfolioRepository(dbFile);

        assertThrows(PortfolioDataAccessException.class, () -> repository.findByOwner("alice"));
        assertThrows(PortfolioDataAccessException.class,
                () -> repository.save(new Portfolio("p1", "alice", "My Portfolio")));
    }

    @Test
    void corruptedTransactionRowThrowsPortfolioDataAccessException() throws Exception {
        DatabaseConnection connectionManager = new DatabaseConnection(folder.resolve("corrupt_tx.db"));
        DatabasePortfolioRepository repository = new DatabasePortfolioRepository(connectionManager);
        Portfolio portfolio = new Portfolio("p1", "alice", "My Portfolio");
        portfolio.addTransaction(new Transaction("t1", APPLE, TransactionType.BUY, 5, 100.0, LocalDate.of(2026, 1, 5)));
        repository.save(portfolio);

        try (Connection connection = connectionManager.openConnection();
             Statement statement = connection.createStatement()) {
            statement.executeUpdate(
                    "UPDATE portfolio_transactions SET asset_class = 'INVALID_CLASS' WHERE portfolio_id = 'p1'");
        }

        assertThrows(PortfolioDataAccessException.class, () -> repository.findByOwner("alice"));
    }

    @Test
    void unwritableLocationThrowsPortfolioDataAccessException() throws Exception {
        Path blocker = folder.resolve("blocker");
        Files.writeString(blocker, "");
        DatabasePortfolioRepository repository = new DatabasePortfolioRepository(blocker.resolve("portfolio.db"));

        assertThrows(PortfolioDataAccessException.class,
                () -> repository.save(new Portfolio("p1", "alice", "My Portfolio")));
    }
}
