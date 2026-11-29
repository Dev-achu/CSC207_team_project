package use_case.account;

/**
 * Output boundary for the Log In use case.
 * Implemented by the log-in presenter and called by {@link LoginInteractor}.
 */
public interface LoginOutputBoundary {

    /**
     * Called when the user logged in successfully.
     *
     * @param outputData details of the logged-in user
     */
    void prepareSuccessView(LoginOutputData outputData);

    /**
     * Called when the user could not be logged in.
     *
     * @param errorMessage a message explaining what went wrong
     */
    void prepareFailView(String errorMessage);
}
