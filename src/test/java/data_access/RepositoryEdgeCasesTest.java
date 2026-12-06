package data_access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import data_access.account.FileUserRepository;
import data_access.account.Pbkdf2PasswordHasher;
import entity.AssetClass;
import entity.Portfolio;
import entity.PricePoint;
import entity.Security;
import entity.Transaction;
import entity.TransactionType;
import entity.User;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import use_case.PortfolioDataAccessException;
import use_case.account.UserDataAccessException;
import use_case.stock_lookup.StockLookupDataAccessInterface;

/** Regression tests for repositories, password hashing, demo data, and corrupt cache resilience. */
class RepositoryEdgeCasesTest {
  @TempDir Path tempDir;

  @Test
  void pbkdf2HasherRejectsNullPasswordAndTrailingDollarInHash() {
    Pbkdf2PasswordHasher hasher = new Pbkdf2PasswordHasher(100);
    String valid = hasher.hash("secret123");

    assertTrue(hasher.matches("secret123", valid));
    assertFalse(hasher.matches("secret123", valid + "$"));
    assertFalse(hasher.matches("secret123", valid + "$$$"));
    assertFalse(hasher.matches("secret123", "other$100$YQ==$YQ=="));
    assertThrows(IllegalArgumentException.class, () -> hasher.hash(null));
    assertThrows(IllegalArgumentException.class, () -> new Pbkdf2PasswordHasher(0));
  }

  @Test
  void fileUserRepositoryClearsDirtyCacheWhenWriteFailsAndRejectsNullRecords() throws Exception {
    Path dirAsFile = tempDir.resolve("not-a-file");
    Files.createDirectories(dirAsFile);
    FileUserRepository unwritable = new FileUserRepository(dirAsFile);

    assertThrows(
        UserDataAccessException.class, () -> unwritable.save(new User("u1", "alice", "hash")));
    // Failed save must NOT leak the unsaved user into the in-memory cache.
    assertThrows(UserDataAccessException.class, () -> unwritable.findByUsername("alice"));

    FileUserRepository validRepo = new FileUserRepository(tempDir.resolve("users.json"));
    assertThrows(UserDataAccessException.class, () -> validRepo.save(null));

    Path nullEntry = tempDir.resolve("null-user.json");
    Files.writeString(nullEntry, "[null]");
    FileUserRepository badRepo = new FileUserRepository(nullEntry);
    assertThrows(UserDataAccessException.class, () -> badRepo.findByUsername("alice"));
  }

  @Test
  void filePortfolioRepositoryRejectsNullPortfolioAndNullJsonEntries() throws Exception {
    FilePortfolioRepository repo = new FilePortfolioRepository(tempDir.resolve("portfolios.json"));
    assertThrows(PortfolioDataAccessException.class, () -> repo.save(null));
    assertNull(repo.findByOwner(null));

    Path nullPortfolio = tempDir.resolve("null-portfolio.json");
    Files.writeString(nullPortfolio, "[null]");
    assertThrows(
        PortfolioDataAccessException.class,
        () -> new FilePortfolioRepository(nullPortfolio).findByOwner("alice"));

    Path nullTx = tempDir.resolve("null-tx.json");
    Files.writeString(
        nullTx,
        "[{\"id\":\"p1\",\"ownerUsername\":\"alice\",\"name\":\"Main\",\"transactions\":[null]}]");
    assertThrows(
        PortfolioDataAccessException.class,
        () -> new FilePortfolioRepository(nullTx).findByOwner("alice"));
  }

  @Test
  void databasePortfolioRepositoryCannotOverwriteAnotherUsersPortfolioByIdCollision() {
    DatabasePortfolioRepository repo =
        new DatabasePortfolioRepository(tempDir.resolve("collision.db"));
    Security apple = new Security("AAPL", "Apple Inc.", AssetClass.STOCK);
    Portfolio alice = new Portfolio("shared-id", "alice", "Alice Portfolio");
    alice.addTransaction(
        new Transaction("t1", apple, TransactionType.BUY, 10, 150, LocalDate.of(2026, 1, 5)));
    repo.save(alice);

    Portfolio bob = new Portfolio("shared-id", "bob", "Bob Portfolio");
    assertThrows(PortfolioDataAccessException.class, () -> repo.save(bob));

    Portfolio reloadedAlice = repo.findByOwner("alice");
    assertNotNull(reloadedAlice);
    assertEquals(1, reloadedAlice.getTransactions().size());
    assertNull(repo.findByOwner("bob"));
  }

  @Test
  void demoStockDataAccessNormalizesAliasesAndHandlesInvalidDateRanges() throws Exception {
    LocalDate today = LocalDate.of(2026, 11, 20);
    DemoStockDataAccess demo = new DemoStockDataAccess(today);

    assertNotNull(demo.findSecurity(" aapl "));
    assertEquals("XIU", demo.findSecurity("XIU.TO").getTicker());
    assertEquals("XIU", demo.findSecurity("XIU.TRT").getTicker());
    assertEquals(38.0, demo.getCurrentPrice("xiu.to"), 1e-6);
    assertEquals(38.0, demo.priceOn("XIU.TRT", today), 1e-6);
    assertEquals(
        "S&P 500", demo.getBenchmarkSeries("S&P 500", today.minusDays(14), today).getName());
    assertEquals(
        "S&P/TSX 60", demo.getBenchmarkSeries("TSX", today.minusDays(14), today).getName());

    // Reversed or null ranges must return empty/null rather than throwing or returning a point.
    assertTrue(demo.getPriceHistory("AAPL", today, today.minusDays(1)).isEmpty());
    assertTrue(demo.getPriceHistory("AAPL", null, today).isEmpty());
    assertNull(demo.getBenchmarkSeries("SPY", today, today.minusDays(1)));
    assertNull(demo.getBenchmarkSeries("SPY", null, today));
  }

  @Test
  void alphaVantageHandlesCorruptCachedOverviewPayloadGracefully() throws Exception {
    DatabaseConnection db = new DatabaseConnection(tempDir.resolve("corrupt-overview.db"));
    DatabaseMarketDataCache cache = new DatabaseMarketDataCache(db);
    Instant now = Instant.parse("2026-11-20T18:00:00Z");
    cache.savePrices(
        "AAPL",
        DatabaseMarketDataCache.DAILY,
        DatabaseMarketDataCache.ALPHA_VANTAGE,
        now,
        List.of(new PricePoint(LocalDate.of(2026, 11, 20), 220.0)));
    cache.saveOverview("AAPL", now, "{not valid json");

    AlphaVantageStockDataAccess gateway =
        new AlphaVantageStockDataAccess("", Clock.fixed(now, ZoneOffset.UTC), uri -> "{}", cache);

    StockLookupDataAccessInterface.Result result = gateway.lookup("AAPL");
    assertEquals(220.0, result.getSnapshot().getQuote().getClose(), 1e-6);
    assertEquals("AAPL", result.getSnapshot().getQuote().getSecurity().getName());
    Security security = gateway.findSecurity("AAPL");
    assertNotNull(security);
    assertEquals("AAPL", security.getTicker());
  }
}
