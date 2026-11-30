package interface_adapter.account;

import use_case.account.LogoutOutputBoundary;
import use_case.account.LogoutOutputData;

/** Clears the session on log-out and returns the user to the log-in screen. */
public class LogoutPresenter implements LogoutOutputBoundary {
    private final LoggedInViewModel loggedInViewModel;
    private final LoginViewModel loginViewModel;

    public LogoutPresenter(LoggedInViewModel loggedInViewModel, LoginViewModel loginViewModel) {
        this.loggedInViewModel = loggedInViewModel;
        this.loginViewModel = loginViewModel;
    }

    /** Clears the session and pre-fills the log-in form with the old username. */
    @Override
    public void prepareSuccessView(LogoutOutputData outputData) {
        loggedInViewModel.setState(new LoggedInState());
        loggedInViewModel.firePropertyChanged();

        LoginState loginState = new LoginState();
        loginState.setUsername(outputData.getUsername());
        loginViewModel.setState(loginState);
        loginViewModel.firePropertyChanged();
    }

    /** Shows the error on the log-in screen; the session is already empty. */
    @Override
    public void prepareFailView(String errorMessage) {
        loginViewModel.getState().setError(errorMessage);
        loginViewModel.firePropertyChanged();
    }
}
