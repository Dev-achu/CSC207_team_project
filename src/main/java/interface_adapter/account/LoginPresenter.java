package interface_adapter.account;

import use_case.account.LoginOutputBoundary;
import use_case.account.LoginOutputData;

/** Turns log-in results into updates for the log-in and session view models. */
public class LoginPresenter implements LoginOutputBoundary {
  private final LoginViewModel loginViewModel;
  private final LoggedInViewModel loggedInViewModel;

  /** Creates a new {@code LoginPresenter}. */
  public LoginPresenter(LoginViewModel loginViewModel, LoggedInViewModel loggedInViewModel) {
    this.loginViewModel = loginViewModel;
    this.loggedInViewModel = loggedInViewModel;
  }

  /** Starts the session and clears the log-in form. */
  @Override
  public void prepareSuccessView(LoginOutputData outputData) {
    LoggedInState session = new LoggedInState();
    session.setUserId(outputData.getUserId());
    session.setUsername(outputData.getUsername());
    loggedInViewModel.setState(session);
    loggedInViewModel.firePropertyChanged();

    loginViewModel.setState(new LoginState());
    loginViewModel.firePropertyChanged();
  }

  /** Keeps the typed username and shows the error. */
  @Override
  public void prepareFailView(String errorMessage) {
    loginViewModel.getState().setError(errorMessage);
    loginViewModel.firePropertyChanged();
  }
}
