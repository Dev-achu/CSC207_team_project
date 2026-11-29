package use_case.account;

/**
 * Output boundary for the Sign Up use case.
 * Implemented by the sign-up presenter and called by {@link SignupInteractor}.
 */
public interface SignupOutputBoundary {

    /**
     * Called when the account was created. The new user is now logged in.
     *
     * @param outputData details of the new user
     */
    void prepareSuccessView(SignupOutputData outputData);

    /**
     * Called when the account could not be created.
     *
     * @param errorMessage a message explaining what went wrong
     */
    void prepareFailView(String errorMessage);
}
