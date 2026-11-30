package data_access;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Manages JDBC connections to the application's SQLite database.
 * Both {@link DatabaseUserRepository} and {@link DatabasePortfolioRepository}
 * use this class so they can share a single SQLite database file while
 * translating low-level {@link SQLException}s into their respective use-case
 * data access exceptions.
 */
public class DatabaseConnection {
    /** Default SQLite file used when the application runs locally. */
    public static final Path DEFAULT_DATABASE_FILE = Path.of("portfolio_tracker.db");

    private final Path databaseFile;
    private final String jdbcUrl;

    /**
     * Creates a connection manager backed by the default local SQLite file
     * ({@code portfolio_tracker.db}).
     */
    public DatabaseConnection() {
        this(DEFAULT_DATABASE_FILE);
    }

    /**
     * Creates a connection manager backed by the given SQLite database file.
     * The file does not need to exist yet; SQLite creates it when the first
     * connection is opened.
     *
     * @param databaseFile path to the SQLite database file
     * @throws IllegalArgumentException if databaseFile is null
     */
    public DatabaseConnection(Path databaseFile) {
        if (databaseFile == null) {
            throw new IllegalArgumentException("Database file path must not be null.");
        }
        this.databaseFile = databaseFile;
        this.jdbcUrl = "jdbc:sqlite:" + databaseFile.toAbsolutePath();
    }

    /**
     * Creates a connection manager for an explicit SQLite JDBC URL
     * (for example {@code jdbc:sqlite:portfolio_tracker.db}).
     *
     * @param jdbcUrl the JDBC connection URL
     * @throws IllegalArgumentException if jdbcUrl is null or blank
     */
    public DatabaseConnection(String jdbcUrl) {
        if (jdbcUrl == null || jdbcUrl.isBlank()) {
            throw new IllegalArgumentException("JDBC URL must not be empty.");
        }
        this.databaseFile = null;
        this.jdbcUrl = jdbcUrl.trim();
    }

    /**
     * Opens a new JDBC connection to the configured SQLite database with
     * foreign key constraints enabled.
     *
     * @return an open {@link Connection}
     * @throws SQLException if the parent directory cannot be created or the
     *                      database cannot be opened
     */
    public Connection openConnection() throws SQLException {
        if (databaseFile != null) {
            Path parent = databaseFile.toAbsolutePath().getParent();
            if (parent != null) {
                try {
                    Files.createDirectories(parent);
                } catch (IOException e) {
                    throw new SQLException("Could not create parent directory for " + databaseFile, e);
                }
            }
        }
        Connection connection = DriverManager.getConnection(jdbcUrl);
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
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

    public Path getDatabaseFile() {
        return databaseFile;
    }

    public String getJdbcUrl() {
        return jdbcUrl;
    }
}
