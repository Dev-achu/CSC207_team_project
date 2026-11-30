package app;

import data_access.AlphaVantageStockDataAccess;
import data_access.InMemoryPortfolioRepository;
import data_access.account.FileUserRepository;
import data_access.account.Pbkdf2PasswordHasher;
import interface_adapter.account.LoggedInViewModel;
import interface_adapter.account.LoginController;
import interface_adapter.account.LoginPresenter;
import interface_adapter.account.LoginViewModel;
import interface_adapter.account.LogoutController;
import interface_adapter.account.LogoutPresenter;
import interface_adapter.account.SignupController;
import interface_adapter.account.SignupPresenter;
import interface_adapter.account.SignupViewModel;
import use_case.PortfolioRepository;
import use_case.UserRepository;
import use_case.account.LoginInteractor;
import use_case.account.LogoutInteractor;
import use_case.account.PasswordHasher;
import use_case.account.PasswordPolicy;
import use_case.account.SignupInteractor;
import view.account.AccountViewManager;
import view.account.LoggedInView;
import view.account.LoginView;
import view.account.SignupView;

import javax.swing.JFrame;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.awt.BorderLayout;
import java.io.IOException;
import java.nio.file.Path;

/**
 * Starts the account screens and connects stock lookup and the rebalancing
 * planner to the shared login session.
 */
public final class AccountApp {
    /** Where accounts are saved. Listed in .gitignore so it is never committed. */
    private static final Path USERS_FILE = Path.of("users.json");

    private AccountApp() {
    }

    /** Loads the stock data configuration and opens the account window on Swing's event thread. */
    public static void main(String[] args) throws IOException {
        // Plain (not bold) text in Java's default look, matching the other screens.
        UIManager.put("swing.boldMetal", Boolean.FALSE);
        AlphaVantageStockDataAccess stockData = new AlphaVantageStockDataAccess(StockLookupApp.readApiKey());
        SwingUtilities.invokeLater(() -> {
            AccountViewManager screens = createScreens(
                    new FileUserRepository(USERS_FILE), new Pbkdf2PasswordHasher(), stockData);
            JFrame window = new JFrame("Portfolio Tracker");
            window.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            window.setContentPane(screens);
            window.pack();
            window.setMinimumSize(window.getSize());
            window.setLocationRelativeTo(null);
            window.setVisible(true);
        });
    }

    /**
     * Wires the sign-up, log-in and log-out flows and returns their screens,
     * starting on the log-in screen with stock data requests disabled.
     *
     * @param users  where accounts are loaded and saved
     * @param hasher hashes and checks passwords
     * @return the account screens, ready to place in a window
     */
    public static AccountViewManager createScreens(UserRepository users, PasswordHasher hasher) {
        return createScreens(users, hasher, new AlphaVantageStockDataAccess(""));
    }

    /** Builds the login flow and gives the feature screens the same session model and portfolios. */
    private static AccountViewManager createScreens(UserRepository users, PasswordHasher hasher,
                                                   AlphaVantageStockDataAccess stockData) {
        SignupViewModel signupViewModel = new SignupViewModel();
        LoginViewModel loginViewModel = new LoginViewModel();
        LoggedInViewModel loggedInViewModel = new LoggedInViewModel();

        SignupController signupController = new SignupController(new SignupInteractor(
                users, hasher, new PasswordPolicy(), new SignupPresenter(signupViewModel, loggedInViewModel)));
        LoginController loginController = new LoginController(new LoginInteractor(
                users, hasher, new LoginPresenter(loginViewModel, loggedInViewModel)));
        LogoutController logoutController = new LogoutController(new LogoutInteractor(
                new LogoutPresenter(loggedInViewModel, loginViewModel)), loggedInViewModel);

        AccountViewManager screens = new AccountViewManager(signupViewModel.getViewName(),
                loginViewModel.getViewName(), loggedInViewModel.getViewName(), loggedInViewModel);
        SignupView signupView = new SignupView(signupController, signupViewModel, screens::showLogin);
        LoginView loginView = new LoginView(loginController, loginViewModel, screens::showSignup);
        LoggedInView loggedInView = new LoggedInView(logoutController, loggedInViewModel);

        // One portfolio store for every feature, so stocks bought in Stock Lookup
        // are the ones the Rebalancing Planner plans trades for.
        PortfolioRepository portfolios = new InMemoryPortfolioRepository();
        JTabbedPane features = new JTabbedPane();
        features.setName("featureTabs");
        features.addTab("Stock Lookup",
                StockLookupApp.createView(stockData, stockData, portfolios, loggedInViewModel));
        features.addTab("Rebalance", RebalanceApp.createView(portfolios, stockData, loggedInViewModel));
        loggedInView.add(features, BorderLayout.CENTER);

        screens.addScreen(signupView.getViewName(), signupView);
        screens.addScreen(loginView.getViewName(), loginView);
        screens.addScreen(loggedInView.getViewName(), loggedInView);
        screens.showLogin();
        return screens;
    }
}
