package data_access.account;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import entity.User;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import use_case.account.UserDataAccessException;

/** Tests saving and loading users with {@link FileUserRepository}. */
class FileUserRepositoryTest {
  @TempDir Path folder;

  @Test
  void missingFileMeansNoUsers() {
    FileUserRepository repository = new FileUserRepository(folder.resolve("users.json"));

    assertFalse(repository.existsByUsername("alice"));
    assertNull(repository.findByUsername("alice"));
    assertNull(repository.findById("1"));
  }

  @Test
  void savedUserCanBeFoundByUsernameAndId() {
    FileUserRepository repository = new FileUserRepository(folder.resolve("users.json"));
    User alice = new User("1", "alice", "hash");

    repository.save(alice);

    assertTrue(repository.existsByUsername("alice"));
    assertTrue(repository.existsByUsername("  alice  "));
    assertEquals("hash", repository.findByUsername("alice").getPasswordHash());
    assertEquals(alice, repository.findById("1"));
  }

  @Test
  void usersSurviveARestart() {
    Path file = folder.resolve("users.json");
    new FileUserRepository(file).save(new User("1", "alice", "hash"));

    User loaded = new FileUserRepository(file).findByUsername("alice");

    assertEquals("1", loaded.getId());
    assertEquals("hash", loaded.getPasswordHash());
  }

  @Test
  void savingSameIdReplacesTheUser() {
    Path file = folder.resolve("users.json");
    FileUserRepository repository = new FileUserRepository(file);
    repository.save(new User("1", "alice", "old"));

    repository.save(new User("1", "alice", "new"));

    assertEquals("new", new FileUserRepository(file).findById("1").getPasswordHash());
  }

  @Test
  void usernamesAreNotCaseSensitive() {
    FileUserRepository repository = new FileUserRepository(folder.resolve("users.json"));
    repository.save(new User("1", "alice", "hash"));

    assertTrue(repository.existsByUsername("Alice"));
    assertTrue(repository.existsByUsername("ALICE"));
    assertEquals("1", repository.findByUsername("aLiCe").getId());
    assertEquals("alice", repository.findByUsername("ALICE").getUsername());
    assertFalse(repository.existsByUsername("alicia"));
  }

  @Test
  void corruptFileIsReportedAsDataAccessError() throws Exception {
    Path file = folder.resolve("users.json");
    Files.writeString(file, "{ not valid json");

    FileUserRepository repository = new FileUserRepository(file);

    assertThrows(UserDataAccessException.class, () -> repository.findByUsername("alice"));
  }

  @Test
  void recordWithMissingFieldIsReportedAsDataAccessError() throws Exception {
    Path file = folder.resolve("users.json");
    Files.writeString(file, "[{\"id\": \"1\", \"username\": \"alice\"}]");

    FileUserRepository repository = new FileUserRepository(file);

    assertThrows(UserDataAccessException.class, () -> repository.findById("1"));
  }

  @Test
  void unwritableLocationIsReportedAsDataAccessError() throws Exception {
    // A regular file cannot be used as a parent folder.
    Path blocker = folder.resolve("blocker");
    Files.writeString(blocker, "");
    FileUserRepository repository = new FileUserRepository(blocker.resolve("users.json"));

    assertThrows(
        UserDataAccessException.class, () -> repository.save(new User("1", "alice", "hash")));
  }
}
