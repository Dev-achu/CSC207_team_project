package interface_adapter.account;

/**
 * The current session. Empty fields mean no one is logged in.
 * The session lives here, not in the interactors.
 */
public class LoggedInState {
    private String userId = "";
    private String username = "";

    /** Returns true if a user is currently logged in. */
    public boolean isLoggedIn() {
        return !username.isEmpty();
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }
}
