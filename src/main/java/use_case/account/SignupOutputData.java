package use_case.account;

/**
 * The result of a successful sign-up, passed from the interactor to the
 * presenter through {@link SignupOutputBoundary}. It never contains the
 * password or its hash.
 */
public class SignupOutputData {
    private final String userId;
    private final String username;

    /**
     * Creates the output data.
     *
     * @param userId   the new user's unique id
     * @param username the new user's username
     */
    public SignupOutputData(String userId, String username) {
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
