package view.account;

import interface_adapter.account.LoginController;
import interface_adapter.account.LoginState;
import interface_adapter.account.LoginViewModel;
import view.common.StyledButton;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;

/**
 * The log-in screen. It sends the typed username and password to the
 * {@link LoginController} and redraws itself whenever {@link LoginViewModel} changes.
 * It holds no business rules: all checks happen in the log-in use case.
 */
public class LoginView extends JPanel {
    private final LoginController controller;
    private final LoginViewModel viewModel;

    private final JTextField usernameField = new JTextField(24);
    private final JPasswordField passwordField = new JPasswordField(24);
    private final JButton loginButton = new StyledButton("Log in", true);
    private final JButton toSignupButton = new StyledButton("Create an account", false);
    private final JLabel errorLabel = new JLabel(" ");

    /**
     * Creates the screen.
     *
     * @param controller  runs the log-in use case
     * @param viewModel   the state this screen displays
     * @param showSignup  switches to the sign-up screen
     */
    public LoginView(LoginController controller, LoginViewModel viewModel, Runnable showSignup) {
        super(new BorderLayout());
        this.controller = controller;
        this.viewModel = viewModel;
        nameComponents();

        AccountForm form = new AccountForm("Log in", "Welcome back to Portfolio Tracker.");
        form.addField("Username", usernameField);
        form.addField("Password", passwordField);
        form.addErrorBanner(errorLabel);
        form.addButtons(loginButton, toSignupButton);
        add(form, BorderLayout.CENTER);

        loginButton.addActionListener(e -> submit());
        passwordField.addActionListener(e -> submit());
        toSignupButton.addActionListener(e -> showSignup.run());
        viewModel.addPropertyChangeListener(e -> onEdt(() -> show((LoginState) e.getNewValue())));
        show(viewModel.getState());
    }

    public String getViewName() {
        return viewModel.getViewName();
    }

    /** Records the typed username in the state, then hands the input to the controller. */
    private void submit() {
        String username = usernameField.getText();
        viewModel.getState().setUsername(username);
        controller.execute(username, new String(passwordField.getPassword()));
    }

    /** Copies the state onto the screen. The password is always cleared. */
    private void show(LoginState state) {
        usernameField.setText(state.getUsername());
        passwordField.setText("");
        AccountForm.showError(errorLabel, state.getError());
    }

    /** Names let tests find components without depending on the layout. */
    private void nameComponents() {
        usernameField.setName("loginUsername");
        passwordField.setName("loginPassword");
        loginButton.setName("loginButton");
        toSignupButton.setName("toSignupButton");
        errorLabel.setName("loginError");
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
