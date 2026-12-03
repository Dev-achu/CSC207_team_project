package interface_adapter.account;

import use_case.account.LogoutInputBoundary;
import use_case.account.LogoutInputData;

/** Logs out the user currently held in the session. */
public class LogoutController {
  private final LogoutInputBoundary logoutInteractor;
  private final LoggedInViewModel loggedInViewModel;

  /** Creates a new {@code LogoutController}. */
  public LogoutController(
      LogoutInputBoundary logoutInteractor, LoggedInViewModel loggedInViewModel) {
    this.logoutInteractor = logoutInteractor;
    this.loggedInViewModel = loggedInViewModel;
  }

  /** Reads the username from the session and runs the log-out use case. */
  public void execute() {
    String username = loggedInViewModel.getState().getUsername();
    logoutInteractor.execute(new LogoutInputData(username));
  }
}
