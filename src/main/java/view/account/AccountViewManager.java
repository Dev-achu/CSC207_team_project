package view.account;

import interface_adapter.account.LoggedInState;
import interface_adapter.account.LoggedInViewModel;
import view.common.AppStyle;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.CardLayout;

/**
 * Holds the account screens and shows one at a time.
 * It follows the session in {@link LoggedInViewModel}: starting a session shows
 * the logged-in screen and ending one shows the log-in screen. Switching between
 * sign-up and log-in is plain navigation, so the views ask for it directly.
 */
public class AccountViewManager extends JPanel {
    private final CardLayout cards = new CardLayout();
    private final String signupName;
    private final String loginName;
    private final String loggedInName;
    private String current;

    /**
     * Creates an empty manager. Add the screens with {@link #addScreen}.
     *
     * @param signupName        the name of the sign-up screen
     * @param loginName         the name of the log-in screen
     * @param loggedInName      the name of the logged-in screen
     * @param loggedInViewModel the session to follow
     */
    public AccountViewManager(String signupName, String loginName, String loggedInName,
                              LoggedInViewModel loggedInViewModel) {
        this.signupName = signupName;
        this.loginName = loginName;
        this.loggedInName = loggedInName;
        setLayout(cards);
        setBackground(AppStyle.PAGE);
        loggedInViewModel.addPropertyChangeListener(e -> onEdt(() -> follow((LoggedInState) e.getNewValue())));
    }

    /**
     * Adds a screen that can be shown by name.
     *
     * @param name   the screen's name
     * @param screen the screen itself
     */
    public void addScreen(String name, JComponent screen) {
        add(screen, name);
    }

    public void showSignup() {
        show(signupName);
    }

    public void showLogin() {
        show(loginName);
    }

    /** Returns the name of the screen currently shown. */
    public String getCurrentScreen() {
        return current;
    }

    private void follow(LoggedInState session) {
        show(session.isLoggedIn() ? loggedInName : loginName);
    }

    private void show(String name) {
        cards.show(this, name);
        current = name;
    }

    /** Swing components must only be touched on the event dispatch thread. */
    private static void onEdt(Runnable update) {
        if (SwingUtilities.isEventDispatchThread()) {
            update.run();
        } else {
            SwingUtilities.invokeLater(update);
        }
    }
}
