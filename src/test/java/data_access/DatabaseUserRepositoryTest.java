package data_access;

import entity.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import use_case.account.UserDataAccessException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests saving and loading users with {@link DatabaseUserRepository}. */
class DatabaseUserRepositoryTest {
    @TempDir
    Path folder;

    @Test
    void emptyDatabaseMeansNoUsers() {
        DatabaseUserRepository repository = new DatabaseUserRepository(folder.resolve("users.db"));

        assertFalse(repository.existsByUsername("alice"));
        assertFalse(repository.existsByUsername(null));
        assertFalse(repository.existsByUsername("   "));
        assertNull(repository.findByUsername("alice"));
        assertNull(repository.findById("1"));
        assertNull(repository.findById(null));
        assertNull(repository.findById("   "));
    }

    @Test
    void savedUserCanBeFoundByUsernameAndId() {
        DatabaseUserRepository repository = new DatabaseUserRepository(folder.resolve("users.db"));
        User alice = new User("1", "alice", "hash");

        repository.save(alice);

        assertTrue(repository.existsByUsername("alice"));
        assertTrue(repository.existsByUsername("  alice  "));
        assertEquals("hash", repository.findByUsername("alice").getPasswordHash());
        assertEquals(alice, repository.findById("1"));
    }

    @Test
    void usersSurviveARestart() {
        Path dbFile = folder.resolve("users.db");
        new DatabaseUserRepository(dbFile).save(new User("1", "alice", "hash"));

        User loaded = new DatabaseUserRepository(dbFile).findByUsername("alice");

        assertNotNull(loaded);
        assertEquals("1", loaded.getId());
        assertEquals("alice", loaded.getUsername());
        assertEquals("hash", loaded.getPasswordHash());
    }

    @Test
    void savingSameIdReplacesTheUser() {
        Path dbFile = folder.resolve("users.db");
        DatabaseUserRepository repository = new DatabaseUserRepository(dbFile);
        repository.save(new User("1", "alice", "old"));

        repository.save(new User("1", "alice", "new"));

        assertEquals("new", new DatabaseUserRepository(dbFile).findById("1").getPasswordHash());
    }

    @Test
    void duplicateUsernameWithDifferentIdIsReportedAsDataAccessError() {
        DatabaseUserRepository repository = new DatabaseUserRepository(folder.resolve("users.db"));
        repository.save(new User("1", "alice", "hash1"));

        assertThrows(UserDataAccessException.class,
                () -> repository.save(new User("2", "alice", "hash2")));
    }

    @Test
    void usernamesAreCaseSensitive() {
        DatabaseUserRepository repository = new DatabaseUserRepository(folder.resolve("users.db"));
        repository.save(new User("1", "alice", "hash"));

        assertFalse(repository.existsByUsername("Alice"));
    }

    @Test
    void savingNullUserIsReportedAsDataAccessError() {
        DatabaseUserRepository repository = new DatabaseUserRepository(folder.resolve("users.db"));

        assertThrows(UserDataAccessException.class, () -> repository.save(null));
    }

    @Test
    void corruptDatabaseFileIsReportedAsDataAccessError() throws Exception {
        Path dbFile = folder.resolve("corrupt.db");
        Files.writeString(dbFile, "not a valid sqlite database header");

        DatabaseUserRepository repository = new DatabaseUserRepository(dbFile);

        assertThrows(UserDataAccessException.class, () -> repository.findByUsername("alice"));
        assertThrows(UserDataAccessException.class, () -> repository.findById("1"));
        assertThrows(UserDataAccessException.class, () -> repository.save(new User("1", "alice", "hash")));
    }

    @Test
    void recordWithBlankFieldIsReportedAsDataAccessError() throws Exception {
        Path dbFile = folder.resolve("invalid_row.db");
        DatabaseConnection connectionManager = new DatabaseConnection(dbFile);
        DatabaseUserRepository repository = new DatabaseUserRepository(connectionManager);
        repository.save(new User("1", "alice", "hash"));

        try (Connection connection = connectionManager.openConnection();
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("UPDATE users SET password_hash = '   ' WHERE id = '1'");
        }

        assertThrows(UserDataAccessException.class, () -> repository.findById("1"));
        assertThrows(UserDataAccessException.class, () -> repository.findByUsername("alice"));
    }

    @Test
    void unwritableLocationIsReportedAsDataAccessError() throws Exception {
        Path blocker = folder.resolve("blocker");
        Files.writeString(blocker, "");
        DatabaseUserRepository repository = new DatabaseUserRepository(blocker.resolve("users.db"));

        assertThrows(UserDataAccessException.class,
                () -> repository.save(new User("1", "alice", "hash")));
    }
}
