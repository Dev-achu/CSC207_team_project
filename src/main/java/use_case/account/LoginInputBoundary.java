package use_case.account;

/**
 * Input boundary for the Log In use case.
 * Implemented by {@link LoginInteractor} and called by the log-in controller,
 * so the controller depends on this abstraction rather than the interactor.
 */
public interface LoginInputBoundary {

    /**
     * Tries to log a user in.
     *
     * @param inputData the username and password the user entered
     */
    void execute(LoginInputData inputData);
}
