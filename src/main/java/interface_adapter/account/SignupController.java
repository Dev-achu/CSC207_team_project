package interface_adapter.account;

import use_case.account.SignupInputBoundary;
import use_case.account.SignupInputData;

/** Passes the username and password typed in the sign-up view to the use case. */
public class SignupController {
  private final SignupInputBoundary signupInteractor;

  /** Creates a new {@code SignupController}. */
  public SignupController(SignupInputBoundary signupInteractor) {
    this.signupInteractor = signupInteractor;
  }

  /** Wraps the typed credentials and runs the sign-up use case. */
  public void execute(String username, String password) {
    signupInteractor.execute(new SignupInputData(username, password));
  }
}
