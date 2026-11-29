package use_case.account;

/**
 * The input for signing up: created by the controller and passed to the
 * interactor through {@link SignupInputBoundary}.
 */
public class SignupInputData {
    private final String username;
    private final String password;

    /**
     * Creates the input data.
     *
     * @param username the username the user entered
     * @param password the plain-text password the user entered
     */
    public SignupInputData(String username, String password) {
        this.username = username;
        this.password = password;
    }

    public String getUsername() {
        return username;
    }

    public String getPassword() {
        return password;
    }
}
