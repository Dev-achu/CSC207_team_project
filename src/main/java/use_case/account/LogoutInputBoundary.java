package use_case.account;

/**
 * Input boundary for the Log Out use case.
 * Implemented by {@link LogoutInteractor} and called by the log-out controller,
 * so the controller depends on this abstraction rather than the interactor.
 */
public interface LogoutInputBoundary {

    /**
     * Logs the current user out.
     *
     * @param inputData the username of the user who is logging out
     */
    void execute(LogoutInputData inputData);
}
