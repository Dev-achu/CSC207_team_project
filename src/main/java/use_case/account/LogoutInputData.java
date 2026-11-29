package use_case.account;

/**
 * The input for logging out: created by the controller and passed to the
 * interactor through {@link LogoutInputBoundary}.
 */
public class LogoutInputData {
    private final String username;

    /**
     * Creates the input data.
     *
     * @param username the username of the user who is currently logged in
     */
    public LogoutInputData(String username) {
        this.username = username;
    }

    public String getUsername() {
        return username;
    }
}
