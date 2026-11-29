package use_case.account;

/**
 * The input for logging in: created by the controller and passed to the
 * interactor through {@link LoginInputBoundary}.
 */
public class LoginInputData {
    private final String username;
    private final String password;

    /**
     * Creates the input data.
     *
     * @param username the username the user entered
     * @param password the plain-text password the user entered
     */
    public LoginInputData(String username, String password) {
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
