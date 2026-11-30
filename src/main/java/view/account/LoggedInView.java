package view.account;

import interface_adapter.account.LoggedInState;
import interface_adapter.account.LoggedInViewModel;
import interface_adapter.account.LogoutController;
import view.common.AppStyle;
import view.common.StyledButton;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;

/**
 * The screen shown while a user is logged in: a header with the app name, the
 * user's name and a log-out button, above the signed-in content (added by the app).
 */
public class LoggedInView extends JPanel {
    private final LoggedInViewModel viewModel;

    private final JLabel greetingLabel = new JLabel(" ");

    /**
     * Creates the screen.
     *
     * @param logoutController runs the log-out use case
     * @param viewModel        the session state this screen displays
     */
    public LoggedInView(LogoutController logoutController, LoggedInViewModel viewModel) {
        super(new BorderLayout(0, 12));
        this.viewModel = viewModel;
        setBackground(AppStyle.PAGE);
        setBorder(BorderFactory.createEmptyBorder(20, 24, 24, 24));

        JButton logoutButton = new StyledButton("Log out", false);
        greetingLabel.setName("greeting");
        logoutButton.setName("logoutButton");
        add(buildHeader(logoutButton), BorderLayout.NORTH);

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

    /** Title and greeting on the left, log-out on the right, matching the dashboard header. */
    private JPanel buildHeader(JButton logoutButton) {
        JLabel title = new JLabel("Portfolio Tracker");
        title.setFont(AppStyle.TITLE);
        title.setForeground(AppStyle.TEXT);
        greetingLabel.setFont(AppStyle.BASE);
        greetingLabel.setForeground(AppStyle.MUTED);

        JPanel titles = new JPanel(new GridLayout(2, 1, 0, 2));
        titles.setOpaque(false);
        titles.add(title);
        titles.add(greetingLabel);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        actions.setOpaque(false);
        actions.add(logoutButton);

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.add(titles, BorderLayout.WEST);
        header.add(actions, BorderLayout.EAST);
        return header;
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
