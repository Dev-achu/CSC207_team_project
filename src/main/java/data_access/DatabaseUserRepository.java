package data_access;

import entity.User;
import use_case.UserRepository;
import use_case.account.UserDataAccessException;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * SQLite implementation of {@link UserRepository}.
 * Stores registered users in a {@code users} table so accounts persist across
 * restarts. Any database or data-integrity error is wrapped in a
 * {@link UserDataAccessException}.
 */
public class DatabaseUserRepository implements UserRepository {
    private static final String CREATE_USERS_TABLE =
            "CREATE TABLE IF NOT EXISTS users ("
                    + "id TEXT PRIMARY KEY, "
                    + "username TEXT NOT NULL UNIQUE, "
                    + "password_hash TEXT NOT NULL"
                    + ")";

    private static final String SELECT_BY_USERNAME =
            "SELECT id, username, password_hash FROM users WHERE username = ?";

    private static final String SELECT_BY_ID =
            "SELECT id, username, password_hash FROM users WHERE id = ?";

    private static final String UPSERT_USER =
            "INSERT INTO users (id, username, password_hash) VALUES (?, ?, ?) "
                    + "ON CONFLICT(id) DO UPDATE SET "
                    + "username = excluded.username, "
                    + "password_hash = excluded.password_hash";

    private final DatabaseConnection database;

    /**
     * Creates a user repository backed by the default SQLite database file.
     */
    public DatabaseUserRepository() {
        this(new DatabaseConnection());
    }

    /**
     * Creates a user repository backed by the given SQLite database file.
     *
     * @param databaseFile path to the SQLite database file
     */
    public DatabaseUserRepository(Path databaseFile) {
        this(new DatabaseConnection(databaseFile));
    }

    /**
     * Creates a user repository backed by the given JDBC URL.
     *
     * @param jdbcUrl the SQLite JDBC URL
     */
    public DatabaseUserRepository(String jdbcUrl) {
        this(new DatabaseConnection(jdbcUrl));
    }

    /**
     * Creates a user repository using a shared {@link DatabaseConnection}.
     *
     * @param database the database connection manager
     * @throws IllegalArgumentException if database is null
     */
    public DatabaseUserRepository(DatabaseConnection database) {
        if (database == null) {
            throw new IllegalArgumentException("Database connection must not be null.");
        }
        this.database = database;
    }

    @Override
    public boolean existsByUsername(String username) {
        return findByUsername(username) != null;
    }

    @Override
    public User findByUsername(String username) {
        if (username == null) {
            return null;
        }
        String wanted = username.trim();
        if (wanted.isEmpty()) {
            return null;
        }
        try (Connection connection = openAndInitialize();
             PreparedStatement statement = connection.prepareStatement(SELECT_BY_USERNAME)) {
            statement.setString(1, wanted);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) {
                    return null;
                }
                return mapUser(rows);
            }
        } catch (SQLException | IllegalArgumentException e) {
            throw new UserDataAccessException("Could not load user by username \"" + wanted + "\".", e);
        }
    }

    @Override
    public User findById(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        try (Connection connection = openAndInitialize();
             PreparedStatement statement = connection.prepareStatement(SELECT_BY_ID)) {
            statement.setString(1, id);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) {
                    return null;
                }
                return mapUser(rows);
            }
        } catch (SQLException | IllegalArgumentException e) {
            throw new UserDataAccessException("Could not load user with id \"" + id + "\".", e);
        }
    }

    @Override
    public void save(User user) {
        if (user == null) {
            throw new UserDataAccessException("Cannot save a null user.");
        }
        try (Connection connection = openAndInitialize();
             PreparedStatement statement = connection.prepareStatement(UPSERT_USER)) {
            statement.setString(1, user.getId());
            statement.setString(2, user.getUsername());
            statement.setString(3, user.getPasswordHash());
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new UserDataAccessException("Could not save user \"" + user.getUsername() + "\".", e);
        }
    }

    private Connection openAndInitialize() throws SQLException {
        Connection connection = database.openConnection();
        try (Statement statement = connection.createStatement()) {
            statement.execute(CREATE_USERS_TABLE);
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

    private static User mapUser(ResultSet rows) throws SQLException {
        String id = rows.getString("id");
        String username = rows.getString("username");
        String passwordHash = rows.getString("password_hash");
        return new User(id, username, passwordHash);
    }
}
