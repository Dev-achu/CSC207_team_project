package use_case.account;

import entity.User;
import use_case.UserRepository;

/**
 * UC1 Account &amp; Session: logs an existing user in.
 *
 * <p>Main flow: check the username and password were entered, load the user,
 * check the password against the stored hash, then tell the presenter to
 * show the dashboard.</p>
 *
 * <p>Error cases: empty username or password, user not found, wrong
 * password, and a storage failure.</p>
 *
 * <p>The interactor depends only on abstractions ({@link UserRepository},
 * {@link PasswordHasher}, {@link LoginOutputBoundary}) injected through the
 * constructor.</p>
 */
public class LoginInteractor implements LoginInputBoundary {
    private final UserRepository userRepository;
    private final PasswordHasher passwordHasher;
    private final LoginOutputBoundary presenter;

    /**
     * Creates the interactor.
     *
     * @param userRepository where users are loaded from
     * @param passwordHasher checks the typed password against the stored hash
     * @param presenter      receives the result of the log-in
     */
    public LoginInteractor(UserRepository userRepository,
                           PasswordHasher passwordHasher,
                           LoginOutputBoundary presenter) {
        this.userRepository = userRepository;
        this.passwordHasher = passwordHasher;
        this.presenter = presenter;
    }

    @Override
    public void execute(LoginInputData inputData) {
        // 1. Both fields must be filled in.
        String username = inputData.getUsername() == null ? "" : inputData.getUsername().trim();
        if (username.isEmpty()) {
            presenter.prepareFailView("Username must not be empty.");
            return;
        }
        String password = inputData.getPassword();
        if (password == null || password.isEmpty()) {
            presenter.prepareFailView("Password must not be empty.");
            return;
        }

        try {
            // 2. Load the user.
            User user = userRepository.findByUsername(username);
            if (user == null) {
                presenter.prepareFailView("No account found for username \"" + username + "\".");
                return;
            }

            // 3. Check the password.
            if (!passwordHasher.matches(password, user.getPasswordHash())) {
                presenter.prepareFailView("Incorrect password for \"" + username + "\".");
                return;
            }

            // 4. Report success so the presenter can show the dashboard.
            presenter.prepareSuccessView(new LoginOutputData(user.getId(), user.getUsername()));
        } catch (UserDataAccessException e) {
            presenter.prepareFailView("Could not log in right now. Please try again later.");
        }
    }
}
