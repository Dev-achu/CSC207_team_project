package use_case.account;

/**
 * Turns plain-text passwords into hashes and checks passwords against them.
 * It lives in the use case layer so that the sign-up and log-in interactors do not
 * depend on a specific hashing algorithm or library (Dependency Inversion).
 * The {@link entity.User} entity only ever stores the result of {@link #hash(String)}.
 */
public interface PasswordHasher {

    /**
     * Hashes a plain-text password so it can be stored safely.
     * The result should include anything needed to check it later (such as a salt).
     *
     * @param rawPassword the password the user typed
     * @return the hashed password; never null or blank
     */
    String hash(String rawPassword);

    /**
     * Checks whether a plain-text password matches a stored hash.
     *
     * @param rawPassword  the password the user typed
     * @param passwordHash a hash previously returned by {@link #hash(String)}
     * @return true if the password matches the hash, false otherwise
     */
    boolean matches(String rawPassword, String passwordHash);
}
