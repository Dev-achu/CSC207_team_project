package use_case.account;

/**
 * The result of a successful log-out, passed from the interactor to the
 * presenter through {@link LogoutOutputBoundary}.
 */
public class LogoutOutputData {
    private final String username;

    /**
     * Creates the output data.
     *
     * @param username the username of the user who logged out
     */
    public LogoutOutputData(String username) {
        this.username = username;
    }

    public String getUsername() {
        return username;
    }
}
