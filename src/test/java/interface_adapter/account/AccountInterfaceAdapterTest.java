package interface_adapter.account;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import use_case.account.LoginInputData;
import use_case.account.LoginOutputData;
import use_case.account.LogoutInputData;
import use_case.account.LogoutOutputData;
import use_case.account.SignupInputData;
import use_case.account.SignupOutputData;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests the UC1 presenters and controllers in interface_adapter.account. */
class AccountInterfaceAdapterTest {
    private LoginViewModel loginViewModel;
    private SignupViewModel signupViewModel;
    private LoggedInViewModel loggedInViewModel;

    /** Number of change events each view model has fired. */
    private int loginEvents;
    private int signupEvents;
    private int sessionEvents;

    @BeforeEach
    void setUp() {
        loginViewModel = new LoginViewModel();
        signupViewModel = new SignupViewModel();
        loggedInViewModel = new LoggedInViewModel();
        loginViewModel.addPropertyChangeListener(e -> loginEvents++);
        signupViewModel.addPropertyChangeListener(e -> signupEvents++);
        loggedInViewModel.addPropertyChangeListener(e -> sessionEvents++);
    }

    /** Puts a user in the session, as a successful log-in would. */
    private void startSession(String userId, String username) {
        loggedInViewModel.getState().setUserId(userId);
        loggedInViewModel.getState().setUsername(username);
    }

    // ---- Presenters ----

    @Test
    void loginSuccessStartsSessionAndClearsForm() {
        loginViewModel.getState().setUsername("alice");
        loginViewModel.getState().setError("old error");

        new LoginPresenter(loginViewModel, loggedInViewModel)
                .prepareSuccessView(new LoginOutputData("id-1", "alice"));

        assertTrue(loggedInViewModel.getState().isLoggedIn());
        assertEquals("id-1", loggedInViewModel.getState().getUserId());
        assertEquals("alice", loggedInViewModel.getState().getUsername());
        assertEquals("", loginViewModel.getState().getUsername());
        assertEquals("", loginViewModel.getState().getError());
        assertEquals(1, sessionEvents);
        assertEquals(1, loginEvents);
    }

    @Test
    void loginFailureShowsErrorAndKeepsUsername() {
        loginViewModel.getState().setUsername("alice");

        new LoginPresenter(loginViewModel, loggedInViewModel).prepareFailView("Incorrect password.");

        assertEquals("Incorrect password.", loginViewModel.getState().getError());
        assertEquals("alice", loginViewModel.getState().getUsername());
        assertFalse(loggedInViewModel.getState().isLoggedIn());
        assertEquals(0, sessionEvents);
        assertEquals(1, loginEvents);
    }

    @Test
    void signupSuccessStartsSessionAndClearsForm() {
        signupViewModel.getState().setUsername("bob");
        signupViewModel.getState().setError("old error");

        new SignupPresenter(signupViewModel, loggedInViewModel)
                .prepareSuccessView(new SignupOutputData("id-2", "bob"));

        assertEquals("id-2", loggedInViewModel.getState().getUserId());
        assertEquals("bob", loggedInViewModel.getState().getUsername());
        assertEquals("", signupViewModel.getState().getUsername());
        assertEquals("", signupViewModel.getState().getError());
        assertEquals(1, sessionEvents);
        assertEquals(1, signupEvents);
    }

    @Test
    void signupFailureShowsErrorAndKeepsUsername() {
        signupViewModel.getState().setUsername("bob");

        new SignupPresenter(signupViewModel, loggedInViewModel).prepareFailView("Username taken.");

        assertEquals("Username taken.", signupViewModel.getState().getError());
        assertEquals("bob", signupViewModel.getState().getUsername());
        assertFalse(loggedInViewModel.getState().isLoggedIn());
        assertEquals(0, sessionEvents);
    }

    @Test
    void logoutSuccessClearsSessionAndPrefillsLogin() {
        startSession("id-1", "alice");
        loginViewModel.getState().setError("old error");

        new LogoutPresenter(loggedInViewModel, loginViewModel)
                .prepareSuccessView(new LogoutOutputData("alice"));

        assertFalse(loggedInViewModel.getState().isLoggedIn());
        assertEquals("", loggedInViewModel.getState().getUserId());
        assertEquals("alice", loginViewModel.getState().getUsername());
        assertEquals("", loginViewModel.getState().getError());
        assertEquals(1, sessionEvents);
        assertEquals(1, loginEvents);
    }

    @Test
    void logoutFailureShowsErrorOnLoginScreen() {
        new LogoutPresenter(loggedInViewModel, loginViewModel).prepareFailView("No user is logged in.");

        assertEquals("No user is logged in.", loginViewModel.getState().getError());
        assertEquals(1, loginEvents);
    }

    // ---- Controllers: each passes view input to its use case unchanged ----

    @Test
    void loginControllerPassesCredentials() {
        List<LoginInputData> received = new ArrayList<>();
        new LoginController(received::add).execute("alice", "secret");

        assertEquals(1, received.size());
        assertEquals("alice", received.get(0).getUsername());
        assertEquals("secret", received.get(0).getPassword());
    }

    @Test
    void signupControllerPassesCredentials() {
        List<SignupInputData> received = new ArrayList<>();
        new SignupController(received::add).execute("bob", "secret");

        assertEquals(1, received.size());
        assertEquals("bob", received.get(0).getUsername());
        assertEquals("secret", received.get(0).getPassword());
    }

    @Test
    void logoutControllerUsesSessionUsername() {
        startSession("id-1", "alice");
        List<LogoutInputData> received = new ArrayList<>();
        new LogoutController(received::add, loggedInViewModel).execute();

        assertEquals(1, received.size());
        assertEquals("alice", received.get(0).getUsername());
    }
}
