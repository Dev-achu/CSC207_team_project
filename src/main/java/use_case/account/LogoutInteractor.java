package use_case.account;

/**
 * UC1 Account &amp; Session: logs the current user out.
 *
 * <p>Main flow: check that a user is logged in, then tell the presenter to
 * clear the session and return to the log-in screen. The interactor keeps no
 * session state itself; the session lives in the interface adapter layer.</p>
 *
 * <p>Error case: no user is logged in.</p>
 */
public class LogoutInteractor implements LogoutInputBoundary {
    private final LogoutOutputBoundary presenter;

    /**
     * Creates the interactor.
     *
     * @param presenter receives the result of the log-out
     */
    public LogoutInteractor(LogoutOutputBoundary presenter) {
        this.presenter = presenter;
    }

    @Override
    public void execute(LogoutInputData inputData) {
        String username = inputData.getUsername() == null ? "" : inputData.getUsername().trim();
        if (username.isEmpty()) {
            presenter.prepareFailView("No user is logged in.");
            return;
        }
        presenter.prepareSuccessView(new LogoutOutputData(username));
    }
}
