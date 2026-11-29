package use_case.account;

/**
 * The result of a successful log-in, passed from the interactor to the
 * presenter through {@link LoginOutputBoundary}. It never contains the
 * password or its hash.
 */
public class LoginOutputData {
    private final String userId;
    private final String username;

    /**
     * Creates the output data.
     *
     * @param userId   the logged-in user's unique id
     * @param username the logged-in user's username
     */
    public LoginOutputData(String userId, String username) {
        this.userId = userId;
        this.username = username;
    }

    public String getUserId() {
        return userId;
    }

    public String getUsername() {
        return username;
    }
}
