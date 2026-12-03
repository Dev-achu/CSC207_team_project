package interface_adapter.account;

import interface_adapter.ViewModel;

/**
 * Observable session state. Views listen to it to switch between the log-in screen and the
 * dashboard.
 */
public class LoggedInViewModel extends ViewModel<LoggedInState> {

  /** Creates a new {@code LoggedInViewModel}. */
  public LoggedInViewModel() {
    super("logged in");
    setState(new LoggedInState());
  }
}
