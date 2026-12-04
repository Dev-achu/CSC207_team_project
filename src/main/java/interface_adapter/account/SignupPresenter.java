package interface_adapter.account;

import use_case.account.SignupOutputBoundary;
import use_case.account.SignupOutputData;

/**
 * Turns sign-up results into updates for the sign-up and session view models. A successful sign-up
 * also logs the new user in.
 */
public class SignupPresenter implements SignupOutputBoundary {
  private final SignupViewModel signupViewModel;
  private final LoggedInViewModel loggedInViewModel;

  /** Creates a new {@code SignupPresenter}. */
  public SignupPresenter(SignupViewModel signupViewModel, LoggedInViewModel loggedInViewModel) {
    this.signupViewModel = signupViewModel;
    this.loggedInViewModel = loggedInViewModel;
  }

  /** Starts the session for the new user and clears the sign-up form. */
  @Override
  public void prepareSuccessView(SignupOutputData outputData) {
    LoggedInState session = new LoggedInState();
    session.setUserId(outputData.getUserId());
    session.setUsername(outputData.getUsername());
    loggedInViewModel.setState(session);
    loggedInViewModel.firePropertyChanged();

    signupViewModel.setState(new SignupState());
    signupViewModel.firePropertyChanged();
  }

  /** Keeps the typed username and shows the error. */
  @Override
  public void prepareFailView(String errorMessage) {
    signupViewModel.getState().setError(errorMessage);
    signupViewModel.firePropertyChanged();
  }
}
