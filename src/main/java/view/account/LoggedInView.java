package view.account;

import interface_adapter.account.LoggedInState;
import interface_adapter.account.LoggedInViewModel;
import interface_adapter.account.LogoutController;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.FlowLayout;

/**
 * The screen shown while a user is logged in. It greets the user and offers a
 * log-out button. It stands in for the dashboard until UC2 provides one.
 */
public class LoggedInView extends JPanel {
    private final LoggedInViewModel viewModel;

    private final JLabel greetingLabel = new JLabel(" ");
    private final JButton logoutButton = new JButton("Log out");

    /**
     * Creates the screen.
     *
     * @param logoutController runs the log-out use case
     * @param viewModel        the session state this screen displays
     */
    public LoggedInView(LogoutController logoutController, LoggedInViewModel viewModel) {
        super(new BorderLayout(0, 12));
        this.viewModel = viewModel;
        setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));
        greetingLabel.setName("greeting");
        logoutButton.setName("logoutButton");

        JPanel top = new JPanel(new BorderLayout());
        top.add(greetingLabel, BorderLayout.WEST);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        actions.add(logoutButton);
        top.add(actions, BorderLayout.EAST);
        add(top, BorderLayout.NORTH);
        add(new JLabel("Your dashboard will appear here."), BorderLayout.CENTER);

        logoutButton.addActionListener(e -> logoutController.execute());
        viewModel.addPropertyChangeListener(e -> onEdt(() -> show((LoggedInState) e.getNewValue())));
        show(viewModel.getState());
    }

    public String getViewName() {
        return viewModel.getViewName();
    }

    private void show(LoggedInState state) {
        greetingLabel.setText(state.isLoggedIn() ? "Logged in as " + state.getUsername() : " ");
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
