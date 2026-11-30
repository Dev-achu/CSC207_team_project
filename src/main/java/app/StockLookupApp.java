package app;

import interface_adapter.account.LoggedInViewModel;
import interface_adapter.dashboard.AddTransactionController;
import interface_adapter.dashboard.DashboardPresenter;
import interface_adapter.dashboard.DashboardViewModel;
import interface_adapter.stock_lookup.StockLookupController;
import interface_adapter.stock_lookup.StockLookupPresenter;
import interface_adapter.stock_lookup.StockLookupViewModel;
import use_case.PortfolioRepository;
import use_case.dashboard.AddTransactionInteractor;
import use_case.dashboard.DashboardStockDataAccessInterface;
import use_case.stock_lookup.StockLookupDataAccessInterface;
import use_case.stock_lookup.StockLookupInteractor;
import view.StockLookupView;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Assembles stock lookup and connects purchases to the signed-in account. */
public final class StockLookupApp {
    private static final String API_KEY_NAME = "ALPHAVANTAGE_API_KEY";

    private StockLookupApp() {
    }

    /** Opens stock lookup through the account login flow. */
    public static void main(String[] args) throws IOException {
        AccountApp.main(args);
    }

    /** Composes the screen using the account application's shared session. */
    public static StockLookupView createView(StockLookupDataAccessInterface stockData,
                                             DashboardStockDataAccessInterface dashboardData,
                                             PortfolioRepository portfolios, LoggedInViewModel session) {
        return createView(stockData, dashboardData, portfolios, session, () -> { });
    }

    /** Composes the screen and runs a callback whenever a purchase is recorded. */
    public static StockLookupView createView(StockLookupDataAccessInterface stockData,
                                             DashboardStockDataAccessInterface dashboardData,
                                             PortfolioRepository portfolios, LoggedInViewModel session,
                                             Runnable onPurchaseRecorded) {
        StockLookupViewModel lookupModel = new StockLookupViewModel();
        StockLookupPresenter lookupPresenter = new StockLookupPresenter(lookupModel);
        StockLookupInteractor lookup = new StockLookupInteractor(stockData, lookupPresenter);
        StockLookupController lookupController = new StockLookupController(lookup);

        DashboardViewModel dashboardModel = new DashboardViewModel();
        DashboardPresenter dashboardPresenter = new DashboardPresenter(dashboardModel);
        AddTransactionInteractor addTransaction = new AddTransactionInteractor(
                portfolios, dashboardData, dashboardPresenter);
        AddTransactionController transactionController = new AddTransactionController(addTransaction);

        return new StockLookupView(
                lookupController, lookupModel, transactionController, dashboardModel, session, onPurchaseRecorded);
    }

    /** Checks the environment first, then the local .env file. */
    static String readApiKey() throws IOException {
        String environmentKey = System.getenv(API_KEY_NAME);
        if (environmentKey != null && !environmentKey.isBlank()) {
            return environmentKey.strip();
        }

        Path envFile = Path.of(".env");
        if (Files.isRegularFile(envFile)) {
            for (String line : Files.readAllLines(envFile)) {
                String[] entry = line.split("=", 2);
                if (entry.length == 2 && API_KEY_NAME.equals(entry[0].strip())) {
                    String value = entry[1].strip();
                    if (value.length() >= 2 && (value.startsWith("\"") && value.endsWith("\"")
                            || value.startsWith("'") && value.endsWith("'"))) {
                        return value.substring(1, value.length() - 1);
                    }
                    return value;
                }
            }
        }
        return "";
    }
}
