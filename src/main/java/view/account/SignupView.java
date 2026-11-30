package view.account;

import interface_adapter.account.SignupController;
import interface_adapter.account.SignupState;
import interface_adapter.account.SignupViewModel;
import view.common.StyledButton;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;

/**
 * The sign-up screen. It sends the typed username and password to the
 * {@link SignupController} and redraws itself whenever {@link SignupViewModel} changes.
 * It holds no business rules: all checks happen in the sign-up use case.
 */
public class SignupView extends JPanel {
    private final SignupController controller;
    private final SignupViewModel viewModel;

    private final JTextField usernameField = new JTextField(24);
    private final JPasswordField passwordField = new JPasswordField(24);
    private final JButton signupButton = new StyledButton("Sign up", true);
    private final JButton toLoginButton = new StyledButton("I already have an account", false);
    private final JLabel errorLabel = new JLabel(" ");

    /**
     * Creates the screen.
     *
     * @param controller  runs the sign-up use case
     * @param viewModel   the state this screen displays
     * @param showLogin   switches to the log-in screen
     */
    public SignupView(SignupController controller, SignupViewModel viewModel, Runnable showLogin) {
        super(new BorderLayout());
        this.controller = controller;
        this.viewModel = viewModel;
        nameComponents();

        AccountForm form = new AccountForm("Create an account", "Your portfolio stays private to you.");
        form.addField("Username", usernameField);
        form.addField("Password", passwordField);
        form.addErrorBanner(errorLabel);
        form.addButtons(signupButton, toLoginButton);
        add(form, BorderLayout.CENTER);

        signupButton.addActionListener(e -> submit());
        passwordField.addActionListener(e -> submit());
        toLoginButton.addActionListener(e -> showLogin.run());
        viewModel.addPropertyChangeListener(e -> onEdt(() -> show((SignupState) e.getNewValue())));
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
    private void show(SignupState state) {
        usernameField.setText(state.getUsername());
        passwordField.setText("");
        AccountForm.showError(errorLabel, state.getError());
    }

    /** Names let tests find components without depending on the layout. */
    private void nameComponents() {
        usernameField.setName("signupUsername");
        passwordField.setName("signupPassword");
        signupButton.setName("signupButton");
        toLoginButton.setName("toLoginButton");
        errorLabel.setName("signupError");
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
