package data_access.account;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import entity.User;
import use_case.UserRepository;
import use_case.account.UserDataAccessException;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Stores users in a JSON file so accounts survive restarts.
 * The file is read on first use and rewritten in full on every save.
 * Any read or write failure is reported as a {@link UserDataAccessException}.
 */
public class FileUserRepository implements UserRepository {
    private static final Type RECORD_LIST = new TypeToken<List<UserRecord>>() { }.getType();

    private final Path file;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    /** Users keyed by id; null until the file has been loaded. */
    private Map<String, User> usersById;

    /**
     * Creates a repository backed by the given file. The file does not need to
     * exist yet; it is created on the first save.
     *
     * @param file where users are stored
     */
    public FileUserRepository(Path file) {
        this.file = file;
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
        for (User user : users().values()) {
            if (user.getUsername().equals(wanted)) {
                return user;
            }
        }
        return null;
    }

    @Override
    public User findById(String id) {
        return users().get(id);
    }

    @Override
    public void save(User user) {
        Map<String, User> users = users();
        users.put(user.getId(), user);
        write(users);
    }

    /** Returns the cached users, loading them from the file the first time. */
    private Map<String, User> users() {
        if (usersById == null) {
            usersById = read();
        }
        return usersById;
    }

    private Map<String, User> read() {
        Map<String, User> users = new LinkedHashMap<>();
        if (!Files.exists(file)) {
            return users;
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            List<UserRecord> records = gson.fromJson(reader, RECORD_LIST);
            if (records != null) {
                for (UserRecord record : records) {
                    // The User constructor rejects missing fields.
                    User user = new User(record.id, record.username, record.passwordHash);
                    users.put(user.getId(), user);
                }
            }
            return users;
        } catch (IOException | JsonParseException | IllegalArgumentException e) {
            throw new UserDataAccessException("Could not read users from " + file, e);
        }
    }

    /** Writes to a temporary file first so a failed write cannot corrupt the existing file. */
    private void write(Map<String, User> users) {
        List<UserRecord> records = new ArrayList<>();
        for (User user : users.values()) {
            records.add(new UserRecord(user));
        }
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            try (Writer writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                gson.toJson(records, RECORD_LIST, writer);
            }
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UserDataAccessException("Could not save users to " + file, e);
        }
    }

    /** The JSON shape of one user, kept separate so the entity has no storage concerns. */
    private static class UserRecord {
        private String id;
        private String username;
        private String passwordHash;

        /** Used by Gson when reading the file. */
        private UserRecord() {
        }

        UserRecord(User user) {
            this.id = user.getId();
            this.username = user.getUsername();
            this.passwordHash = user.getPasswordHash();
        }
    }
}
