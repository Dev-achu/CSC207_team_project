package interface_adapter.account;

import interface_adapter.ViewModel;

/** Observable state for the sign-up view. */
public class SignupViewModel extends ViewModel<SignupState> {

  /** Creates a new {@code SignupViewModel}. */
  public SignupViewModel() {
    super("sign up");
    setState(new SignupState());
  }
}
