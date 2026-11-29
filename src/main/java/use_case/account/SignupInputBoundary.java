package use_case.account;

/**
 * Input boundary for the Sign Up use case.
 * Implemented by {@link SignupInteractor} and called by the sign-up controller,
 * so the controller depends on this abstraction rather than the interactor.
 */
public interface SignupInputBoundary {

    /**
     * Tries to create a new account.
     *
     * @param inputData the username and password the user entered
     */
    void execute(SignupInputData inputData);
}
