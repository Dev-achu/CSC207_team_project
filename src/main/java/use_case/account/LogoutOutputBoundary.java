package use_case.account;

/**
 * Output boundary for the Log Out use case.
 * Implemented by the log-out presenter and called by {@link LogoutInteractor}.
 * On success the presenter clears the session state and shows the log-in screen.
 */
public interface LogoutOutputBoundary {

    /**
     * Called when the user was logged out.
     *
     * @param outputData details of the user who logged out
     */
    void prepareSuccessView(LogoutOutputData outputData);

    /**
     * Called when there was no one to log out.
     *
     * @param errorMessage a message explaining what went wrong
     */
    void prepareFailView(String errorMessage);
}
