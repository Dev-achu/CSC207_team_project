package interface_adapter.account;

import interface_adapter.ViewModel;

/** Observable state for the log-in view. */
public class LoginViewModel extends ViewModel<LoginState> {

  /** Creates a new {@code LoginViewModel}. */
  public LoginViewModel() {
    super("log in");
    setState(new LoginState());
  }
}
