package interface_adapter.account;

/** What the sign-up view displays: the typed username and any error. */
public class SignupState {
    private String username = "";
    private String error = "";

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    /** Returns the error to show, or an empty string if there is none. */
    public String getError() {
        return error;
    }

    public void setError(String error) {
        this.error = error;
    }
}
