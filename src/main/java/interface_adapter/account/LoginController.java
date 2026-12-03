package interface_adapter.account;

import use_case.account.LoginInputBoundary;
import use_case.account.LoginInputData;

/** Passes the username and password typed in the log-in view to the use case. */
public class LoginController {
  private final LoginInputBoundary loginInteractor;

  /** Creates a new {@code LoginController}. */
  public LoginController(LoginInputBoundary loginInteractor) {
    this.loginInteractor = loginInteractor;
  }

  /** Wraps the typed credentials and runs the log-in use case. */
  public void execute(String username, String password) {
    loginInteractor.execute(new LoginInputData(username, password));
  }
}
