package data_access;

import entity.AssetClass;
import entity.Portfolio;
import entity.Security;
import entity.Transaction;
import entity.TransactionType;
import use_case.PortfolioDataAccessException;
import use_case.PortfolioRepository;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * SQLite implementation of {@link PortfolioRepository}.
 * Persists portfolios and their ordered transactions across restarts and
 * reconstructs holdings when loading. Any database or data-integrity failure
 * is reported as a {@link PortfolioDataAccessException}.
 */
public class DatabasePortfolioRepository implements PortfolioRepository {
    private static final String CREATE_PORTFOLIOS_TABLE =
            "CREATE TABLE IF NOT EXISTS portfolios ("
                    + "id TEXT PRIMARY KEY, "
                    + "owner_username TEXT NOT NULL UNIQUE, "
                    + "name TEXT NOT NULL"
                    + ")";

    private static final String CREATE_TRANSACTIONS_TABLE =
            "CREATE TABLE IF NOT EXISTS portfolio_transactions ("
                    + "portfolio_id TEXT NOT NULL, "
                    + "order_index INTEGER NOT NULL, "
                    + "transaction_id TEXT NOT NULL, "
                    + "ticker TEXT NOT NULL, "
                    + "security_name TEXT, "
                    + "asset_class TEXT NOT NULL, "
                    + "type TEXT NOT NULL, "
                    + "quantity REAL NOT NULL, "
                    + "price REAL NOT NULL, "
                    + "trade_date TEXT NOT NULL, "
                    + "PRIMARY KEY (portfolio_id, order_index), "
                    + "FOREIGN KEY (portfolio_id) REFERENCES portfolios(id) ON DELETE CASCADE"
                    + ")";

    private static final String SELECT_PORTFOLIO_BY_OWNER =
            "SELECT id, owner_username, name FROM portfolios WHERE owner_username = ?";

    private static final String SELECT_TRANSACTIONS_BY_PORTFOLIO =
            "SELECT transaction_id, ticker, security_name, asset_class, type, quantity, price, trade_date "
                    + "FROM portfolio_transactions WHERE portfolio_id = ? ORDER BY order_index ASC";

    private static final String DELETE_EXISTING_PORTFOLIO =
            "DELETE FROM portfolios WHERE owner_username = ? OR id = ?";

    private static final String INSERT_PORTFOLIO =
            "INSERT INTO portfolios (id, owner_username, name) VALUES (?, ?, ?)";

    private static final String INSERT_TRANSACTION =
            "INSERT INTO portfolio_transactions ("
                    + "portfolio_id, order_index, transaction_id, ticker, security_name, "
                    + "asset_class, type, quantity, price, trade_date"
                    + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

    private final DatabaseConnection database;

    /**
     * Creates a portfolio repository backed by the default SQLite database file.
     */
    public DatabasePortfolioRepository() {
        this(new DatabaseConnection());
    }

    /**
     * Creates a portfolio repository backed by the given SQLite database file.
     *
     * @param databaseFile path to the SQLite database file
     */
    public DatabasePortfolioRepository(Path databaseFile) {
        this(new DatabaseConnection(databaseFile));
    }

    /**
     * Creates a portfolio repository backed by the given JDBC URL.
     *
     * @param jdbcUrl the SQLite JDBC URL
     */
    public DatabasePortfolioRepository(String jdbcUrl) {
        this(new DatabaseConnection(jdbcUrl));
    }

    /**
     * Creates a portfolio repository using a shared {@link DatabaseConnection}.
     *
     * @param database the database connection manager
     * @throws IllegalArgumentException if database is null
     */
    public DatabasePortfolioRepository(DatabaseConnection database) {
        if (database == null) {
            throw new IllegalArgumentException("Database connection must not be null.");
        }
        this.database = database;
    }

    @Override
    public Portfolio findByOwner(String username) {
        if (username == null || username.isBlank()) {
            return null;
        }
        try (Connection connection = openAndInitialize();
             PreparedStatement portfolioStatement = connection.prepareStatement(SELECT_PORTFOLIO_BY_OWNER)) {
            portfolioStatement.setString(1, username);
            try (ResultSet portfolioRows = portfolioStatement.executeQuery()) {
                if (!portfolioRows.next()) {
                    return null;
                }
                String portfolioId = portfolioRows.getString("id");
                String ownerUsername = portfolioRows.getString("owner_username");
                String name = portfolioRows.getString("name");
                if (portfolioId == null || portfolioId.isBlank()
                        || ownerUsername == null || ownerUsername.isBlank()
                        || name == null) {
                    throw new PortfolioDataAccessException(
                            "Stored portfolio record is missing required fields for owner \"" + username + "\".");
                }

                Portfolio portfolio = new Portfolio(portfolioId, ownerUsername, name);
                loadTransactions(connection, portfolio);
                return portfolio;
            }
        } catch (PortfolioDataAccessException e) {
            throw e;
        } catch (SQLException | DateTimeParseException | IllegalArgumentException e) {
            throw new PortfolioDataAccessException(
                    "Could not load portfolio for owner \"" + username + "\".", e);
        }
    }

    @Override
    public void save(Portfolio portfolio) {
        if (portfolio == null) {
            throw new PortfolioDataAccessException("Cannot save a null portfolio.");
        }
        if (portfolio.getId() == null || portfolio.getId().isBlank()
                || portfolio.getOwnerUsername() == null || portfolio.getOwnerUsername().isBlank()
                || portfolio.getName() == null) {
            throw new PortfolioDataAccessException("Portfolio id, owner username and name are required.");
        }

        try (Connection connection = openAndInitialize()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement deleteStatement = connection.prepareStatement(DELETE_EXISTING_PORTFOLIO)) {
                    deleteStatement.setString(1, portfolio.getOwnerUsername());
                    deleteStatement.setString(2, portfolio.getId());
                    deleteStatement.executeUpdate();
                }

                try (PreparedStatement insertPortfolio = connection.prepareStatement(INSERT_PORTFOLIO)) {
                    insertPortfolio.setString(1, portfolio.getId());
                    insertPortfolio.setString(2, portfolio.getOwnerUsername());
                    insertPortfolio.setString(3, portfolio.getName());
                    insertPortfolio.executeUpdate();
                }

                List<Transaction> transactions = portfolio.getTransactions();
                try (PreparedStatement insertTransaction = connection.prepareStatement(INSERT_TRANSACTION)) {
                    for (int i = 0; i < transactions.size(); i++) {
                        Transaction transaction = transactions.get(i);
                        Security security = transaction.getSecurity();
                        insertTransaction.setString(1, portfolio.getId());
                        insertTransaction.setInt(2, i);
                        insertTransaction.setString(3, transaction.getId() == null ? "" : transaction.getId());
                        insertTransaction.setString(4, security.getTicker());
                        insertTransaction.setString(5, security.getName());
                        insertTransaction.setString(6, security.getAssetClass().name());
                        insertTransaction.setString(7, transaction.getType().name());
                        insertTransaction.setDouble(8, transaction.getQuantity());
                        insertTransaction.setDouble(9, transaction.getPrice());
                        insertTransaction.setString(10, transaction.getDate().toString());
                        insertTransaction.addBatch();
                    }
                    insertTransaction.executeBatch();
                }

                connection.commit();
            } catch (SQLException | RuntimeException e) {
                try {
                    connection.rollback();
                } catch (SQLException suppressed) {
                    e.addSuppressed(suppressed);
                }
                throw e;
            }
        } catch (PortfolioDataAccessException e) {
            throw e;
        } catch (SQLException | RuntimeException e) {
            throw new PortfolioDataAccessException(
                    "Could not save portfolio for owner \"" + portfolio.getOwnerUsername() + "\".", e);
        }
    }

    private void loadTransactions(Connection connection, Portfolio portfolio) throws SQLException {
        try (PreparedStatement txStatement = connection.prepareStatement(SELECT_TRANSACTIONS_BY_PORTFOLIO)) {
            txStatement.setString(1, portfolio.getId());
            try (ResultSet rows = txStatement.executeQuery()) {
                while (rows.next()) {
                    String transactionId = rows.getString("transaction_id");
                    String ticker = rows.getString("ticker");
                    String securityName = rows.getString("security_name");
                    String assetClassText = rows.getString("asset_class");
                    String typeText = rows.getString("type");
                    double quantity = rows.getDouble("quantity");
                    double price = rows.getDouble("price");
                    String tradeDateText = rows.getString("trade_date");

                    if (assetClassText == null || typeText == null || tradeDateText == null) {
                        throw new PortfolioDataAccessException(
                                "Stored transaction record is missing required fields.");
                    }

                    AssetClass assetClass = AssetClass.valueOf(assetClassText.trim());
                    TransactionType type = TransactionType.valueOf(typeText.trim());
                    LocalDate tradeDate = LocalDate.parse(tradeDateText.trim());
                    Security security = new Security(ticker, securityName, assetClass);
                    Transaction transaction = new Transaction(
                            transactionId, security, type, quantity, price, tradeDate);
                    portfolio.addTransaction(transaction);
                }
            }
        }
    }

    private Connection openAndInitialize() throws SQLException {
        Connection connection = database.openConnection();
        try (Statement statement = connection.createStatement()) {
            statement.execute(CREATE_PORTFOLIOS_TABLE);
            statement.execute(CREATE_TRANSACTIONS_TABLE);
        } catch (SQLException e) {
            try {
                connection.close();
            } catch (SQLException suppressed) {
                e.addSuppressed(suppressed);
            }
            throw e;
        }
        return connection;
    }
}
