package use_case.account;

import entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import use_case.UserRepository;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for the UC1 Account &amp; Session use cases: sign up, log in, log out
 * and the password policy. Every dependency is replaced by a small in-memory
 * stub, so no real storage or hashing library is used.
 */
class AccountInteractorTest {

    private static final String VALID_PASSWORD = "secret123";

    /** Keeps users in a map, and can be told to fail like a broken database. */
    private static class InMemoryUserRepository implements UserRepository {
        private final Map<String, User> usersById = new HashMap<>();
        boolean failing;

        @Override
        public boolean existsByUsername(String username) {
            return findByUsername(username) != null;
        }

        @Override
        public User findByUsername(String username) {
            checkNotFailing();
            String wanted = username == null ? "" : username.trim();
            for (User user : usersById.values()) {
                if (user.getUsername().equals(wanted)) {
                    return user;
                }
            }
            return null;
        }

        @Override
        public User findById(String id) {
            checkNotFailing();
            return usersById.get(id);
        }

        @Override
        public void save(User user) {
            checkNotFailing();
            usersById.put(user.getId(), user);
        }

        int size() {
            return usersById.size();
        }

        private void checkNotFailing() {
            if (failing) {
                throw new UserDataAccessException("Storage is unavailable.");
            }
        }
    }

    /** A predictable stand-in for a real hashing algorithm. */
    private static class FakePasswordHasher implements PasswordHasher {
        @Override
        public String hash(String rawPassword) {
            return "hashed:" + rawPassword;
        }

        @Override
        public boolean matches(String rawPassword, String passwordHash) {
            return hash(rawPassword).equals(passwordHash);
        }
    }

    /** Remembers what the sign-up interactor sent. */
    private static class SignupRecorder implements SignupOutputBoundary {
        SignupOutputData successData;
        String failMessage;

        @Override
        public void prepareSuccessView(SignupOutputData outputData) {
            successData = outputData;
        }

        @Override
        public void prepareFailView(String errorMessage) {
            failMessage = errorMessage;
        }
    }

    /** Remembers what the log-in interactor sent. */
    private static class LoginRecorder implements LoginOutputBoundary {
        LoginOutputData successData;
        String failMessage;

        @Override
        public void prepareSuccessView(LoginOutputData outputData) {
            successData = outputData;
        }

        @Override
        public void prepareFailView(String errorMessage) {
            failMessage = errorMessage;
        }
    }

    /** Remembers what the log-out interactor sent. */
    private static class LogoutRecorder implements LogoutOutputBoundary {
        LogoutOutputData successData;
        String failMessage;

        @Override
        public void prepareSuccessView(LogoutOutputData outputData) {
            successData = outputData;
        }

        @Override
        public void prepareFailView(String errorMessage) {
            failMessage = errorMessage;
        }
    }

    private InMemoryUserRepository repository;
    private FakePasswordHasher hasher;

    @BeforeEach
    void setUp() {
        repository = new InMemoryUserRepository();
        hasher = new FakePasswordHasher();
    }

    private SignupRecorder signup(String username, String password) {
        SignupRecorder presenter = new SignupRecorder();
        new SignupInteractor(repository, hasher, new PasswordPolicy(), presenter)
                .execute(new SignupInputData(username, password));
        return presenter;
    }

    private LoginRecorder login(String username, String password) {
        LoginRecorder presenter = new LoginRecorder();
        new LoginInteractor(repository, hasher, presenter)
                .execute(new LoginInputData(username, password));
        return presenter;
    }

    private LogoutRecorder logout(String username) {
        LogoutRecorder presenter = new LogoutRecorder();
        new LogoutInteractor(presenter).execute(new LogoutInputData(username));
        return presenter;
    }

    private static void assertSignupFailed(SignupRecorder presenter, String expectedMessage) {
        assertNull(presenter.successData);
        assertEquals(expectedMessage, presenter.failMessage);
    }

    private static void assertLoginFailed(LoginRecorder presenter, String expectedMessage) {
        assertNull(presenter.successData);
        assertEquals(expectedMessage, presenter.failMessage);
    }

    @Nested
    class Signup {

        @Test
        void validSignupSavesUserAndReportsSuccess() {
            SignupRecorder presenter = signup("haroun", VALID_PASSWORD);

            assertNull(presenter.failMessage);
            assertNotNull(presenter.successData);
            assertEquals("haroun", presenter.successData.getUsername());

            User saved = repository.findById(presenter.successData.getUserId());
            assertNotNull(saved);
            assertEquals("haroun", saved.getUsername());
        }

        @Test
        void passwordIsStoredHashedNotPlain() {
            SignupRecorder presenter = signup("haroun", VALID_PASSWORD);

            User saved = repository.findById(presenter.successData.getUserId());
            assertNotEquals(VALID_PASSWORD, saved.getPasswordHash());
            assertEquals(hasher.hash(VALID_PASSWORD), saved.getPasswordHash());
        }

        @Test
        void usernameIsTrimmed() {
            SignupRecorder presenter = signup("  haroun  ", VALID_PASSWORD);

            assertEquals("haroun", presenter.successData.getUsername());
            assertTrue(repository.existsByUsername("haroun"));
        }

        @Test
        void eachUserGetsADifferentId() {
            String first = signup("alice", VALID_PASSWORD).successData.getUserId();
            String second = signup("bob", VALID_PASSWORD).successData.getUserId();

            assertNotEquals(first, second);
            assertEquals(2, repository.size());
        }

        @Test
        void emptyOrNullUsernameFails() {
            assertSignupFailed(signup("", VALID_PASSWORD), "Username must not be empty.");
            assertSignupFailed(signup("   ", VALID_PASSWORD), "Username must not be empty.");
            assertSignupFailed(signup(null, VALID_PASSWORD), "Username must not be empty.");
            assertEquals(0, repository.size());
        }

        @Test
        void takenUsernameFails() {
            signup("haroun", VALID_PASSWORD);

            SignupRecorder presenter = signup("haroun", "another456");

            assertSignupFailed(presenter, "Username \"haroun\" is already taken.");
            assertEquals(1, repository.size());
        }

        @Test
        void takenUsernameWithExtraSpacesFails() {
            signup("haroun", VALID_PASSWORD);

            assertSignupFailed(signup(" haroun ", "another456"), "Username \"haroun\" is already taken.");
        }

        @Test
        void emptyPasswordFails() {
            assertSignupFailed(signup("haroun", ""), "Password must not be empty.");
            assertSignupFailed(signup("haroun", null), "Password must not be empty.");
            assertEquals(0, repository.size());
        }

        @Test
        void weakPasswordFails() {
            assertSignupFailed(signup("haroun", "abc12"), "Password must be at least 8 characters long.");
            assertEquals(0, repository.size());
        }

        @Test
        void storageFailureIsReportedAsFailView() {
            repository.failing = true;

            assertSignupFailed(signup("haroun", VALID_PASSWORD),
                    "Could not create your account. Please try again later.");
        }
    }

    @Nested
    class Login {

        @BeforeEach
        void createAccount() {
            signup("haroun", VALID_PASSWORD);
        }

        @Test
        void correctCredentialsLogIn() {
            LoginRecorder presenter = login("haroun", VALID_PASSWORD);

            assertNull(presenter.failMessage);
            assertNotNull(presenter.successData);
            assertEquals("haroun", presenter.successData.getUsername());
            assertEquals(repository.findByUsername("haroun").getId(), presenter.successData.getUserId());
        }

        @Test
        void usernameIsTrimmedBeforeLookup() {
            LoginRecorder presenter = login("  haroun ", VALID_PASSWORD);

            assertNull(presenter.failMessage);
            assertEquals("haroun", presenter.successData.getUsername());
        }

        @Test
        void wrongPasswordFails() {
            assertLoginFailed(login("haroun", "wrongpass1"), "Incorrect password for \"haroun\".");
        }

        @Test
        void unknownUserFails() {
            assertLoginFailed(login("nobody", VALID_PASSWORD), "No account found for username \"nobody\".");
        }

        @Test
        void emptyOrNullUsernameFails() {
            assertLoginFailed(login("", VALID_PASSWORD), "Username must not be empty.");
            assertLoginFailed(login(null, VALID_PASSWORD), "Username must not be empty.");
        }

        @Test
        void emptyOrNullPasswordFails() {
            assertLoginFailed(login("haroun", ""), "Password must not be empty.");
            assertLoginFailed(login("haroun", null), "Password must not be empty.");
        }

        @Test
        void storageFailureIsReportedAsFailView() {
            repository.failing = true;

            assertLoginFailed(login("haroun", VALID_PASSWORD),
                    "Could not log in right now. Please try again later.");
        }
    }

    @Nested
    class Logout {

        @Test
        void loggedInUserLogsOut() {
            LogoutRecorder presenter = logout("haroun");

            assertNull(presenter.failMessage);
            assertNotNull(presenter.successData);
            assertEquals("haroun", presenter.successData.getUsername());
        }

        @Test
        void usernameIsTrimmed() {
            assertEquals("haroun", logout("  haroun  ").successData.getUsername());
        }

        @Test
        void noLoggedInUserFails() {
            for (String username : new String[] {null, "", "   "}) {
                LogoutRecorder presenter = logout(username);
                assertNull(presenter.successData);
                assertEquals("No user is logged in.", presenter.failMessage);
            }
        }
    }

    @Nested
    class Policy {
        private final PasswordPolicy policy = new PasswordPolicy();

        @Test
        void defaultMinimumLengthIsEight() {
            assertEquals(PasswordPolicy.DEFAULT_MIN_LENGTH, policy.getMinLength());
            assertEquals(8, policy.getMinLength());
        }

        @Test
        void strongPasswordIsValid() {
            assertNull(policy.validate(VALID_PASSWORD));
            assertTrue(policy.isValid(VALID_PASSWORD));
        }

        @Test
        void eachRuleHasItsOwnMessage() {
            assertEquals("Password must not be empty.", policy.validate(null));
            assertEquals("Password must not be empty.", policy.validate(""));
            assertEquals("Password must not be only spaces.", policy.validate("        "));
            assertEquals("Password must be at least 8 characters long.", policy.validate("abc1"));
            assertEquals("Password must contain at least one letter.", policy.validate("12345678"));
            assertEquals("Password must contain at least one number.", policy.validate("abcdefgh"));
        }

        @Test
        void weakPasswordIsNotValid() {
            assertFalse(policy.isValid("abcdefgh"));
        }

        @Test
        void customMinimumLengthIsUsed() {
            PasswordPolicy shortPolicy = new PasswordPolicy(4);

            assertTrue(shortPolicy.isValid("ab12"));
            assertEquals("Password must be at least 4 characters long.", shortPolicy.validate("a1"));
        }

        @Test
        void minimumLengthBelowOneIsRejected() {
            assertThrows(IllegalArgumentException.class, () -> new PasswordPolicy(0));
        }
    }
}
