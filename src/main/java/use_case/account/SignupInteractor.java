package use_case.account;

import entity.User;
import use_case.UserRepository;

import java.util.UUID;

/**
 * UC1 Account &amp; Session: creates a new account and logs the user in.
 *
 * <p>Main flow: validate the username and password, check the username is not
 * taken, hash the password, save the new {@link User}, then tell the presenter
 * to show the dashboard.</p>
 *
 * <p>Error cases: empty username, username already taken, empty or weak
 * password, and a storage failure.</p>
 *
 * <p>The interactor depends only on abstractions ({@link UserRepository},
 * {@link PasswordHasher}, {@link SignupOutputBoundary}) and on the
 * {@link PasswordPolicy} rules, all of which are injected through the constructor.</p>
 */
public class SignupInteractor implements SignupInputBoundary {
    private final UserRepository userRepository;
    private final PasswordHasher passwordHasher;
    private final PasswordPolicy passwordPolicy;
    private final SignupOutputBoundary presenter;

    /**
     * Creates the interactor.
     *
     * @param userRepository where users are loaded and saved
     * @param passwordHasher hashes the new password before it is stored
     * @param passwordPolicy the rules a new password must follow
     * @param presenter      receives the result of the sign-up
     */
    public SignupInteractor(UserRepository userRepository,
                            PasswordHasher passwordHasher,
                            PasswordPolicy passwordPolicy,
                            SignupOutputBoundary presenter) {
        this.userRepository = userRepository;
        this.passwordHasher = passwordHasher;
        this.passwordPolicy = passwordPolicy;
        this.presenter = presenter;
    }

    @Override
    public void execute(SignupInputData inputData) {
        // 1. Check the username.
        String username = inputData.getUsername() == null ? "" : inputData.getUsername().trim();
        if (username.isEmpty()) {
            presenter.prepareFailView("Username must not be empty.");
            return;
        }

        // 2. Check the password against the policy.
        String passwordProblem = passwordPolicy.validate(inputData.getPassword());
        if (passwordProblem != null) {
            presenter.prepareFailView(passwordProblem);
            return;
        }

        try {
            // 3. The username must not already be in use.
            if (userRepository.existsByUsername(username)) {
                presenter.prepareFailView("Username \"" + username + "\" is already taken.");
                return;
            }

            // 4. Create and save the user with a hashed password.
            String passwordHash = passwordHasher.hash(inputData.getPassword());
            User user = new User(UUID.randomUUID().toString(), username, passwordHash);
            userRepository.save(user);

            // 5. Report success so the presenter can show the dashboard.
            presenter.prepareSuccessView(new SignupOutputData(user.getId(), user.getUsername()));
        } catch (UserDataAccessException e) {
            presenter.prepareFailView("Could not create your account. Please try again later.");
        }
    }
}
