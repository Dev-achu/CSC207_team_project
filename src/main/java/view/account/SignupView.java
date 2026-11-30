package view.account;

import interface_adapter.account.SignupController;
import interface_adapter.account.SignupState;
import interface_adapter.account.SignupViewModel;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;

/**
 * The sign-up screen. It sends the typed username and password to the
 * {@link SignupController} and redraws itself whenever {@link SignupViewModel} changes.
 * It holds no business rules: all checks happen in the sign-up use case.
 */
public class SignupView extends JPanel {
    private final SignupController controller;
    private final SignupViewModel viewModel;

    private final JTextField usernameField = new JTextField(20);
    private final JPasswordField passwordField = new JPasswordField(20);
    private final JButton signupButton = new JButton("Sign up");
    private final JButton toLoginButton = new JButton("Already have an account? Log in");
    private final JLabel errorLabel = new JLabel(" ");

    /**
     * Creates the screen.
     *
     * @param controller  runs the sign-up use case
     * @param viewModel   the state this screen displays
     * @param showLogin   switches to the log-in screen
     */
    public SignupView(SignupController controller, SignupViewModel viewModel, Runnable showLogin) {
        super(new GridBagLayout());
        this.controller = controller;
        this.viewModel = viewModel;
        setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));
        nameComponents();
        layOut();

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
        errorLabel.setText(state.getError().isEmpty() ? " " : state.getError());
    }

    private void layOut() {
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.anchor = GridBagConstraints.LINE_START;

        JLabel title = new JLabel("Create an account");
        title.setFont(title.getFont().deriveFont(18f));
        c.gridx = 0;
        c.gridy = 0;
        c.gridwidth = 2;
        add(title, c);

        c.gridwidth = 1;
        c.gridy = 1;
        add(labelFor("Username", usernameField), c);
        c.gridx = 1;
        add(usernameField, c);

        c.gridx = 0;
        c.gridy = 2;
        add(labelFor("Password", passwordField), c);
        c.gridx = 1;
        add(passwordField, c);

        errorLabel.setForeground(new Color(0xB00020));
        c.gridx = 0;
        c.gridy = 3;
        c.gridwidth = 2;
        add(errorLabel, c);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        buttons.add(signupButton);
        buttons.add(toLoginButton);
        c.gridy = 4;
        add(buttons, c);
    }

    /** Names let tests find components without depending on the layout. */
    private void nameComponents() {
        usernameField.setName("signupUsername");
        passwordField.setName("signupPassword");
        signupButton.setName("signupButton");
        toLoginButton.setName("toLoginButton");
        errorLabel.setName("signupError");
    }

    private static JLabel labelFor(String text, JTextField field) {
        JLabel label = new JLabel(text);
        label.setLabelFor(field);
        return label;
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
