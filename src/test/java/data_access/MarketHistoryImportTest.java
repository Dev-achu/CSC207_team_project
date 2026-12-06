package data_access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import entity.PricePoint;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Unit tests for {@link MarketHistoryImport} and {@link DatabaseConnection}. */
class MarketHistoryImportTest {
  @TempDir Path tempDir;

  @Test
  void importFileAcceptsUtf8BomHeaderAndUpsertsCloses() throws Exception {
    DatabaseConnection db = new DatabaseConnection(tempDir.resolve("import.db"));
    DatabaseMarketDataCache cache = new DatabaseMarketDataCache(db);
    Path tsv = tempDir.resolve("bom.tsv");
    Files.writeString(
        tsv,
        "\uFEFFticker\ttrading_date\tclose\tretrieved_at\n"
            + "XIU.TO\t2026-01-05\t38.50\t2026-01-06T00:00:00Z\n"
            + "\n"
            + "aapl\t2026-01-05\t195.25\t2026-01-06T00:00:00Z\n");

    int count = MarketHistoryImport.importFile(cache, "Authorized Feed", tsv);

    assertEquals(2, count);
    List<PricePoint> xiu =
        cache.prices(
            "XIU.TRT",
            DatabaseMarketDataCache.DAILY,
            "Authorized Feed",
            LocalDate.of(2026, 1, 1),
            LocalDate.of(2026, 1, 10));
    assertEquals(1, xiu.size());
    assertEquals(38.50, xiu.get(0).getClose(), 1e-6);
  }

  @Test
  void importFileRejectsInvalidSourcesHeadersColumnsDatesAndTickers() throws Exception {
    DatabaseMarketDataCache cache =
        new DatabaseMarketDataCache(new DatabaseConnection(tempDir.resolve("invalid.db")));
    Path valid = tempDir.resolve("valid.tsv");
    Files.writeString(
        valid,
        "ticker\ttrading_date\tclose\tretrieved_at\nAAPL\t2026-01-05\t100\t2026-01-06T00:00:00Z\n");

    assertThrows(
        IllegalArgumentException.class, () -> MarketHistoryImport.importFile(cache, null, valid));
    assertThrows(
        IllegalArgumentException.class, () -> MarketHistoryImport.importFile(cache, "   ", valid));
    assertThrows(
        IllegalArgumentException.class,
        () -> MarketHistoryImport.importFile(cache, "Alpha Vantage", valid));
    assertThrows(
        IllegalArgumentException.class,
        () -> MarketHistoryImport.importFile(cache, "Bad\nSource", valid));

    Path badHeader = tempDir.resolve("bad-header.tsv");
    Files.writeString(badHeader, "symbol\tdate\tclose\tretrieved\n");
    assertThrows(IOException.class, () -> MarketHistoryImport.importFile(cache, "Feed", badHeader));

    Path badCols = tempDir.resolve("bad-cols.tsv");
    Files.writeString(
        badCols, "ticker\ttrading_date\tclose\tretrieved_at\nAAPL\t2026-01-05\t100\n");
    assertThrows(IOException.class, () -> MarketHistoryImport.importFile(cache, "Feed", badCols));

    Path futureTrade = tempDir.resolve("future.tsv");
    Files.writeString(
        futureTrade,
        "ticker\ttrading_date\tclose\tretrieved_at\nAAPL\t2026-01-10\t100\t2026-01-06T00:00:00Z\n");
    assertThrows(
        IOException.class, () -> MarketHistoryImport.importFile(cache, "Feed", futureTrade));

    Path badTicker = tempDir.resolve("bad-ticker.tsv");
    Files.writeString(
        badTicker,
        "ticker\ttrading_date\tclose\tretrieved_at\n$BAD\t2026-01-05\t100\t2026-01-06T00:00:00Z\n");
    assertThrows(IOException.class, () -> MarketHistoryImport.importFile(cache, "Feed", badTicker));
  }

  @Test
  void importYahooCsvNormalizesClassSharesSkipsNullRowsAndRejectsConflicts() throws Exception {
    DatabaseMarketDataCache cache =
        new DatabaseMarketDataCache(new DatabaseConnection(tempDir.resolve("yahoo.db")));
    Instant retrieved = Instant.parse("2026-01-10T00:00:00Z");

    Path csv = tempDir.resolve("BRK-B.csv");
    Files.writeString(
        csv,
        "\uFEFFDate,Open,High,Low,Close,Adj Close,Volume\n"
            + "2026-01-05,400,405,399,404.50,404.50,1000\n"
            + "2026-01-06,null,null,null,null,null,0\n"
            + "2026-01-07,405,410,404,409.00,409.00,1200\n");

    int count = MarketHistoryImport.importYahooCsv(cache, "BRK-B", csv, retrieved);
    assertEquals(2, count);
    List<PricePoint> stored =
        cache.prices(
            "BRK.B",
            DatabaseMarketDataCache.DAILY,
            "Yahoo Finance",
            LocalDate.of(2026, 1, 1),
            LocalDate.of(2026, 1, 10));
    assertEquals(2, stored.size());
    assertEquals(409.00, stored.get(1).getClose(), 1e-6);

    Path empty = tempDir.resolve("empty.csv");
    Files.writeString(empty, "");
    assertThrows(
        IOException.class,
        () -> MarketHistoryImport.importYahooCsv(cache, "AAPL", empty, retrieved));

    Path noUsable = tempDir.resolve("no-usable.csv");
    Files.writeString(noUsable, "Date,Close\n2026-01-05,null\n");
    assertThrows(
        IOException.class,
        () -> MarketHistoryImport.importYahooCsv(cache, "AAPL", noUsable, retrieved));

    Path duplicateClose = tempDir.resolve("dup-col.csv");
    Files.writeString(duplicateClose, "Date,Close,Close\n2026-01-05,100,101\n");
    assertThrows(
        IOException.class,
        () -> MarketHistoryImport.importYahooCsv(cache, "AAPL", duplicateClose, retrieved));

    Path conflicting = tempDir.resolve("conflict.csv");
    Files.writeString(conflicting, "Date,Close\n2026-01-05,100\n2026-01-05,105\n");
    assertThrows(
        IOException.class,
        () -> MarketHistoryImport.importYahooCsv(cache, "AAPL", conflicting, retrieved));
  }

  @Test
  void mainRejectsWrongArgumentCount() {
    assertThrows(
        IllegalArgumentException.class, () -> MarketHistoryImport.main(new String[] {"only-one"}));
    assertThrows(
        IllegalArgumentException.class,
        () -> MarketHistoryImport.main(new String[] {"db", "--wrong-flag", "AAPL", "f.csv", "t"}));
  }

  @Test
  void databaseConnectionValidatesArgumentsAndEnablesForeignKeys() throws Exception {
    assertThrows(IllegalArgumentException.class, () -> new DatabaseConnection((Path) null));
    assertThrows(IllegalArgumentException.class, () -> new DatabaseConnection((String) null));
    assertThrows(IllegalArgumentException.class, () -> new DatabaseConnection("   "));

    Path dbFile = tempDir.resolve("nested/dir/app.db");
    DatabaseConnection connection = new DatabaseConnection(dbFile);
    assertEquals(dbFile, connection.getDatabaseFile());
    assertTrue(connection.getJdbcUrl().startsWith("jdbc:sqlite:"));

    try (Connection sql = connection.openConnection();
        Statement stmt = sql.createStatement();
        ResultSet rs = stmt.executeQuery("PRAGMA foreign_keys")) {
      assertTrue(rs.next());
      assertEquals(1, rs.getInt(1));
    }
  }
}
