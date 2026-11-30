package view.account;

import app.AccountApp;
import entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import use_case.UserRepository;
import use_case.account.PasswordHasher;

import javax.swing.AbstractButton;
import javax.swing.JLabel;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;
import java.awt.Component;
import java.awt.Container;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Drives the real account screens, wired by {@link AccountApp}, through
 * sign-up, log-out and log-in with in-memory stubs for storage and hashing.
 */
class AccountViewsTest {
    private AccountViewManager screens;

    @BeforeEach
    void setUp() throws Exception {
        UserRepository users = new InMemoryUsers();
        PasswordHasher hasher = new PasswordHasher() {
            @Override
            public String hash(String rawPassword) {
                return "hashed:" + rawPassword;
            }

            @Override
            public boolean matches(String rawPassword, String passwordHash) {
                return passwordHash.equals("hashed:" + rawPassword);
            }
        };
        screens = onEdt(() -> AccountApp.createScreens(users, hasher));
    }

    @Test
    void startsOnLoginScreen() throws Exception {
        assertEquals("log in", onEdt(screens::getCurrentScreen));
    }

    @Test
    void linksSwitchBetweenSignupAndLogin() throws Exception {
        click("toSignupButton");
        assertEquals("sign up", onEdt(screens::getCurrentScreen));

        click("toLoginButton");
        assertEquals("log in", onEdt(screens::getCurrentScreen));
    }

    @Test
    void signupLogsInThenLogoutReturnsToPrefilledLogin() throws Exception {
        click("toSignupButton");
        type("signupUsername", "alice");
        type("signupPassword", "secret123");
        click("signupButton");

        assertEquals("logged in", onEdt(screens::getCurrentScreen));
        assertEquals("Logged in as alice", text("greeting"));
        assertEquals("", text("signupUsername"));

        click("logoutButton");

        assertEquals("log in", onEdt(screens::getCurrentScreen));
        assertEquals("alice", text("loginUsername"));
    }

    @Test
    void loggedInScreenHasAllFourFeatureTabsForTheSameUser() throws Exception {
        click("toSignupButton");
        type("signupUsername", "alice");
        type("signupPassword", "secret123");
        click("signupButton");

        JTabbedPane tabs = onEdt(() -> (JTabbedPane) find("featureTabs"));
        assertEquals(4, onEdt(tabs::getTabCount));
        assertEquals("Dashboard", onEdt(() -> tabs.getTitleAt(0)));
        assertEquals("Stock Lookup", onEdt(() -> tabs.getTitleAt(1)));
        assertEquals("Performance", onEdt(() -> tabs.getTitleAt(2)));
        assertEquals("Rebalance", onEdt(() -> tabs.getTitleAt(3)));
        assertEquals("Signed in as alice", text("dashboardUser"));
        assertEquals("Signed in as alice", text("lookupUser"));
        assertEquals("Signed in as alice", text("performanceUser"));
        assertEquals("Signed in as alice", text("rebalanceUser"));

        click("logoutButton");
        assertEquals("Not signed in", text("dashboardUser"));
        assertEquals("Not signed in", text("lookupUser"));
        assertEquals("Not signed in", text("performanceUser"));
        assertEquals("Not signed in", text("rebalanceUser"));
    }

    @Test
    void weakPasswordShowsErrorAndKeepsUsername() throws Exception {
        click("toSignupButton");
        type("signupUsername", "alice");
        type("signupPassword", "short");
        click("signupButton");

        assertEquals("sign up", onEdt(screens::getCurrentScreen));
        assertTrue(text("signupError").startsWith("Password must be at least"));
        assertEquals("alice", text("signupUsername"));
        assertEquals("", text("signupPassword"));
    }

    @Test
    void wrongPasswordShowsErrorThenCorrectPasswordLogsIn() throws Exception {
        click("toSignupButton");
        type("signupUsername", "alice");
        type("signupPassword", "secret123");
        click("signupButton");
        click("logoutButton");

        type("loginPassword", "wrong1234");
        click("loginButton");
        assertEquals("log in", onEdt(screens::getCurrentScreen));
        assertEquals("Incorrect password for \"alice\".", text("loginError"));

        type("loginPassword", "secret123");
        click("loginButton");
        assertEquals("logged in", onEdt(screens::getCurrentScreen));
        assertEquals("Logged in as alice", text("greeting"));
    }

    @Test
    void unknownUserShowsError() throws Exception {
        type("loginUsername", "bob");
        type("loginPassword", "secret123");
        click("loginButton");

        assertEquals("No account found for username \"bob\".", text("loginError"));
    }

    // ---- Helpers ----

    private void click(String name) throws Exception {
        onEdt(() -> {
            ((AbstractButton) find(name)).doClick();
            return null;
        });
    }

    private void type(String name, String value) throws Exception {
        onEdt(() -> {
            ((JTextComponent) find(name)).setText(value);
            return null;
        });
    }

    private String text(String name) throws Exception {
        return onEdt(() -> {
            Component component = find(name);
            return component instanceof JLabel
                    ? ((JLabel) component).getText()
                    : ((JTextComponent) component).getText();
        });
    }

    private Component find(String name) {
        Component found = find(screens, name);
        assertNotNull(found, "No component named " + name);
        return found;
    }

    private static Component find(Container parent, String name) {
        for (Component child : parent.getComponents()) {
            if (name.equals(child.getName())) {
                return child;
            }
            if (child instanceof Container) {
                Component found = find((Container) child, name);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /** Runs Swing work on the event dispatch thread and returns its result. */
    private static <T> T onEdt(Supplier<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> result.set(work.get()));
        return result.get();
    }

    /** Keeps users in a map, standing in for the file repository. */
    private static class InMemoryUsers implements UserRepository {
        private final Map<String, User> byId = new HashMap<>();

        @Override
        public boolean existsByUsername(String username) {
            return findByUsername(username) != null;
        }

        @Override
        public User findByUsername(String username) {
            for (User user : byId.values()) {
                if (user.getUsername().equals(username.trim())) {
                    return user;
                }
            }
            return null;
        }

        @Override
        public User findById(String id) {
            return byId.get(id);
        }

        @Override
        public void save(User user) {
            byId.put(user.getId(), user);
        }
    }
}
