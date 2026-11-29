package use_case.account;

import entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import use_case.UserRepository;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccountInteractorTest {

    private static final String VALID_PASSWORD = "secret123";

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

        private void checkNotFailing() {
            if (failing) {
                throw new UserDataAccessException("Storage is unavailable.");
            }
        }
    }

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

    private static class Recorder
            implements SignupOutputBoundary, LoginOutputBoundary, LogoutOutputBoundary {
        SignupOutputData signupData;
        LoginOutputData loginData;
        LogoutOutputData logoutData;
        String failMessage;

        @Override
        public void prepareSuccessView(SignupOutputData outputData) {
            signupData = outputData;
        }

        @Override
        public void prepareSuccessView(LoginOutputData outputData) {
            loginData = outputData;
        }

        @Override
        public void prepareSuccessView(LogoutOutputData outputData) {
            logoutData = outputData;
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

    private Recorder signup(String username, String password) {
        Recorder presenter = new Recorder();
        new SignupInteractor(repository, hasher, new PasswordPolicy(), presenter)
                .execute(new SignupInputData(username, password));
        return presenter;
    }

    private Recorder login(String username, String password) {
        Recorder presenter = new Recorder();
        new LoginInteractor(repository, hasher, presenter)
                .execute(new LoginInputData(username, password));
        return presenter;
    }

    private Recorder logout(String username) {
        Recorder presenter = new Recorder();
        new LogoutInteractor(presenter).execute(new LogoutInputData(username));
        return presenter;
    }

    private static void assertFailed(Recorder presenter, String expectedMessage) {
        assertNull(presenter.signupData);
        assertNull(presenter.loginData);
        assertNull(presenter.logoutData);
        assertEquals(expectedMessage, presenter.failMessage);
    }

    @Nested
    class Signup {

        @Test
        void validSignupSavesUserAndReportsSuccess() {
            Recorder presenter = signup("haroun", VALID_PASSWORD);

            assertNull(presenter.failMessage);
            assertEquals("haroun", presenter.signupData.getUsername());
            assertNotNull(repository.findById(presenter.signupData.getUserId()));
        }

        @Test
        void passwordIsStoredHashedNotPlain() {
            Recorder presenter = signup("haroun", VALID_PASSWORD);

            User saved = repository.findById(presenter.signupData.getUserId());
            assertEquals(hasher.hash(VALID_PASSWORD), saved.getPasswordHash());
        }

        @Test
        void usernameIsTrimmed() {
            assertEquals("haroun", signup("  haroun  ", VALID_PASSWORD).signupData.getUsername());
            assertTrue(repository.existsByUsername("haroun"));
        }

        @Test
        void eachUserGetsADifferentId() {
            String first = signup("alice", VALID_PASSWORD).signupData.getUserId();
            String second = signup("bob", VALID_PASSWORD).signupData.getUserId();

            assertNotEquals(first, second);
        }

        @Test
        void emptyOrNullUsernameFails() {
            assertFailed(signup("", VALID_PASSWORD), "Username must not be empty.");
            assertFailed(signup("   ", VALID_PASSWORD), "Username must not be empty.");
            assertFailed(signup(null, VALID_PASSWORD), "Username must not be empty.");
        }

        @Test
        void takenUsernameFails() {
            signup("haroun", VALID_PASSWORD);

            assertFailed(signup("haroun", "another456"), "Username \"haroun\" is already taken.");
        }

        @Test
        void passwordRejectedByPolicyFails() {
            assertFailed(signup("haroun", "abc12"), "Password must be at least 8 characters long.");
            assertNull(repository.findByUsername("haroun"));
        }

        @Test
        void storageFailureIsReportedAsFailView() {
            repository.failing = true;

            assertFailed(signup("haroun", VALID_PASSWORD),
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
            Recorder presenter = login("haroun", VALID_PASSWORD);

            assertNull(presenter.failMessage);
            assertEquals("haroun", presenter.loginData.getUsername());
            assertEquals(repository.findByUsername("haroun").getId(), presenter.loginData.getUserId());
        }

        @Test
        void usernameIsTrimmedBeforeLookup() {
            assertEquals("haroun", login("  haroun ", VALID_PASSWORD).loginData.getUsername());
        }

        @Test
        void wrongPasswordFails() {
            assertFailed(login("haroun", "wrongpass1"), "Incorrect password for \"haroun\".");
        }

        @Test
        void unknownUserFails() {
            assertFailed(login("nobody", VALID_PASSWORD), "No account found for username \"nobody\".");
        }

        @Test
        void emptyOrNullUsernameFails() {
            assertFailed(login("", VALID_PASSWORD), "Username must not be empty.");
            assertFailed(login(null, VALID_PASSWORD), "Username must not be empty.");
        }

        @Test
        void emptyOrNullPasswordFails() {
            assertFailed(login("haroun", ""), "Password must not be empty.");
            assertFailed(login("haroun", null), "Password must not be empty.");
        }

        @Test
        void storageFailureIsReportedAsFailView() {
            repository.failing = true;

            assertFailed(login("haroun", VALID_PASSWORD),
                    "Could not log in right now. Please try again later.");
        }
    }

    @Nested
    class Logout {

        @Test
        void loggedInUserLogsOut() {
            Recorder presenter = logout("haroun");

            assertNull(presenter.failMessage);
            assertEquals("haroun", presenter.logoutData.getUsername());
        }

        @Test
        void noLoggedInUserFails() {
            for (String username : new String[] {null, "", "   "}) {
                assertFailed(logout(username), "No user is logged in.");
            }
        }
    }
}
