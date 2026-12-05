package data_access;

import entity.PricePoint;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Stores validated market observations and provider metadata in the local SQLite database. */
public final class DatabaseMarketDataCache {
  static final String ALPHA_VANTAGE = "Alpha Vantage";
  static final String DAILY = "daily";
  static final String WEEKLY = "weekly";
  static final String QUOTE = "quote";
  private final DatabaseConnection database;

  /** Creates a new {@code DatabaseMarketDataCache}. */
  public DatabaseMarketDataCache(DatabaseConnection database) {
    this.database = database;
  }

  private Connection open() throws SQLException {
    Connection connection = database.openConnection();
    try (Statement schema = connection.createStatement()) {
      schema.execute(
          "CREATE TABLE IF NOT EXISTS market_closes (ticker TEXT NOT NULL,"
              + " series TEXT NOT NULL, source TEXT NOT NULL, trading_date TEXT NOT NULL,"
              + " close REAL NOT NULL CHECK(close > 0), retrieved_ms INTEGER NOT NULL,"
              + " PRIMARY KEY(ticker, series, source, trading_date))");
      schema.execute(
          "CREATE TABLE IF NOT EXISTS market_overview (ticker TEXT PRIMARY KEY,"
              + " payload TEXT NOT NULL, retrieved_ms INTEGER NOT NULL)");
      schema.execute(
          "CREATE TABLE IF NOT EXISTS api_requests ("
              + "requested_ms INTEGER NOT NULL, function_name TEXT NOT NULL)");
      return connection;
    } catch (SQLException failure) {
      connection.close();
      throw failure;
    }
  }

  /** Writes a validated series atomically, preserving older dates and newer observations. */
  void savePrices(
      String ticker, String series, String source, Instant retrieved, List<PricePoint> prices)
      throws SQLException {
    try (Connection connection = open();
        PreparedStatement insert =
            connection.prepareStatement(
                "INSERT INTO market_closes VALUES (?, ?, ?, ?, ?, ?) "
                    + "ON CONFLICT(ticker, series, source, trading_date) DO UPDATE SET "
                    + "close=excluded.close, retrieved_ms=excluded.retrieved_ms "
                    + "WHERE excluded.retrieved_ms >= market_closes.retrieved_ms")) {
      connection.setAutoCommit(false);
      try {
        for (PricePoint price : prices) {
          insert.setString(1, ticker);
          insert.setString(2, series);
          insert.setString(3, source);
          insert.setString(4, price.getDate().toString());
          insert.setDouble(5, price.getClose());
          insert.setLong(6, retrieved.toEpochMilli());
          insert.addBatch();
        }
        insert.executeBatch();
        connection.commit();
      } catch (SQLException failure) {
        connection.rollback();
        throw failure;
      }
    }
  }

  /** Reads a single source and interval in trading-date order. */
  List<PricePoint> prices(
      String ticker, String series, String source, LocalDate start, LocalDate end)
      throws SQLException {
    try (Connection connection = open();
        PreparedStatement select =
            connection.prepareStatement(
                "SELECT trading_date, close FROM market_closes WHERE ticker=? AND series=? AND"
                    + " source=? AND trading_date BETWEEN ? AND ? ORDER BY trading_date")) {
      select.setString(1, ticker);
      select.setString(2, series);
      select.setString(3, source);
      select.setString(4, start.toString());
      select.setString(5, end.toString());
      List<PricePoint> prices = new ArrayList<>();
      try (ResultSet rows = select.executeQuery()) {
        while (rows.next()) {
          prices.add(new PricePoint(LocalDate.parse(rows.getString(1)), rows.getDouble(2)));
        }
      }
      return prices;
    }
  }

  /** Chooses one import source for a ticker so distinct price series stay separate. */
  String importSource(String ticker) throws SQLException {
    try (Connection connection = open();
        PreparedStatement select =
            connection.prepareStatement(
                "SELECT source FROM market_closes WHERE ticker=? AND series=? AND source<>?"
                    + " ORDER BY trading_date DESC, retrieved_ms DESC, source LIMIT 1")) {
      select.setString(1, ticker);
      select.setString(2, DAILY);
      select.setString(3, ALPHA_VANTAGE);
      try (ResultSet row = select.executeQuery()) {
        return row.next() ? row.getString(1) : "";
      }
    }
  }

  /** Returns the last retrieval time for the provider's observations of this interval. */
  Instant lastPriceRetrieval(String ticker, String series) throws SQLException {
    try (Connection connection = open();
        PreparedStatement select =
            connection.prepareStatement(
                "SELECT MAX(retrieved_ms) FROM market_closes WHERE ticker=? AND series=? AND"
                    + " source=?")) {
      select.setString(1, ticker);
      select.setString(2, series);
      select.setString(3, ALPHA_VANTAGE);
      try (ResultSet row = select.executeQuery()) {
        return row.next() && row.getObject(1) != null
            ? Instant.ofEpochMilli(row.getLong(1))
            : Instant.EPOCH;
      }
    }
  }

  /** Saves the latest available Alpha Vantage metadata and optional fundamentals. */
  void saveOverview(String ticker, Instant retrieved, String payload) throws SQLException {
    try (Connection connection = open();
        PreparedStatement insert =
            connection.prepareStatement(
                "INSERT INTO market_overview VALUES (?, ?, ?) ON CONFLICT(ticker) DO UPDATE SET "
                    + "payload=excluded.payload, retrieved_ms=excluded.retrieved_ms "
                    + "WHERE excluded.retrieved_ms >= market_overview.retrieved_ms")) {
      insert.setString(1, ticker);
      insert.setString(2, payload);
      insert.setLong(3, retrieved.toEpochMilli());
      insert.executeUpdate();
    }
  }

  /** Reads saved provider metadata together with its independent retrieval time. */
  Overview overview(String ticker) throws SQLException {
    try (Connection connection = open();
        PreparedStatement select =
            connection.prepareStatement(
                "SELECT payload, retrieved_ms FROM market_overview WHERE ticker=?")) {
      select.setString(1, ticker);
      try (ResultSet row = select.executeQuery()) {
        return row.next()
            ? new Overview(row.getString(1), Instant.ofEpochMilli(row.getLong(2)))
            : null;
      }
    }
  }

  /** Records a live provider request timestamp so daily usage survives restarts. */
  void recordApiRequest(Instant requestedAt, String function) throws SQLException {
    try (Connection connection = open();
        PreparedStatement insert =
            connection.prepareStatement(
                "INSERT INTO api_requests (requested_ms, function_name) VALUES (?, ?)")) {
      insert.setLong(1, requestedAt.toEpochMilli());
      insert.setString(2, function);
      insert.executeUpdate();
    }
  }

  /** Counts live provider requests sent on or after {@code since}. */
  int apiRequestsSince(Instant since) throws SQLException {
    try (Connection connection = open();
        PreparedStatement select =
            connection.prepareStatement(
                "SELECT COUNT(*) FROM api_requests WHERE requested_ms >= ?")) {
      select.setLong(1, since.toEpochMilli());
      try (ResultSet row = select.executeQuery()) {
        return row.next() ? row.getInt(1) : 0;
      }
    }
  }

  static final class Overview {
    final String payload;
    final Instant retrieved;

    Overview(String payload, Instant retrieved) {
      this.payload = payload;
      this.retrieved = retrieved;
    }
  }
}
