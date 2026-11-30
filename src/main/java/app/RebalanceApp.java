package app;

import data_access.InMemoryPortfolioRepository;
import entity.AssetClass;
import entity.Portfolio;
import entity.Security;
import entity.Transaction;
import entity.TransactionType;
import interface_adapter.account.LoggedInState;
import interface_adapter.account.LoggedInViewModel;
import interface_adapter.rebalance.RebalanceController;
import interface_adapter.rebalance.RebalancePresenter;
import interface_adapter.rebalance.RebalanceViewModel;
import use_case.PortfolioRepository;
import use_case.dashboard.PriceUnavailableException;
import use_case.rebalance.RebalanceInteractor;
import use_case.rebalance.RebalanceStockDataAccessInterface;
import view.rebalance.RebalanceView;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.awt.Dimension;
import java.time.LocalDate;
import java.util.Map;

/**
 * Wires up the Rebalancing Planner (UC5) screen.
 *
 * <p>{@link #createView} is what the combined app should call: it takes the
 * shared portfolio repository, a current-price source (e.g. the shared
 * {@code AlphaVantageStockDataAccess}) and the shared logged-in state.
 * {@link #main} runs the screen on its own with a demo portfolio and fixed
 * prices, so it can be tried without logging in or using any API requests.</p>
 */
public final class RebalanceApp {
    private static final String DEMO_USER = "demo";

    /** Fixed "current" prices for the demo portfolio. */
    private static final Map<String, Double> DEMO_PRICES = Map.of("AAPL", 200.0, "MSFT", 400.0, "BND", 75.0);

    private RebalanceApp() {
    }

    public static void main(String[] args) {
        // Plain (not bold) text in Java's default look; the combined app's Main should do this too.
        UIManager.put("swing.boldMetal", Boolean.FALSE);
        SwingUtilities.invokeLater(() -> {
            PortfolioRepository portfolios = new InMemoryPortfolioRepository();
            portfolios.save(demoPortfolio());

            LoggedInViewModel session = new LoggedInViewModel();
            RebalanceView view = createView(portfolios, demoPrices(), session);

            LoggedInState demoUser = new LoggedInState();
            demoUser.setUserId(DEMO_USER);
            demoUser.setUsername(DEMO_USER);
            session.setState(demoUser);
            session.firePropertyChanged();

            JFrame window = new JFrame("Rebalance - Demo");
            window.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            window.setContentPane(view);
            window.pack();
            window.setMinimumSize(new Dimension(820, 680));
            window.setSize(new Dimension(980, 800));
            window.setLocationRelativeTo(null);
            window.setVisible(true);
        });
    }

    /**
     * Builds the rebalancing screen and connects it to its use case.
     *
     * @param portfolios the shared portfolio repository (the same one purchases are saved to)
     * @param prices     where current prices come from, e.g. AlphaVantageStockDataAccess
     * @param session    the shared logged-in state; plans are made for the logged-in user
     * @return the ready-to-show rebalancing screen
     */
    public static RebalanceView createView(PortfolioRepository portfolios,
                                           RebalanceStockDataAccessInterface prices,
                                           LoggedInViewModel session) {
        RebalanceViewModel viewModel = new RebalanceViewModel();
        RebalancePresenter presenter = new RebalancePresenter(viewModel);
        RebalanceController controller = new RebalanceController(
                new RebalanceInteractor(portfolios, prices, presenter));
        return new RebalanceView(controller, viewModel, session);
    }

    /**
     * A stock-heavy demo portfolio owned by the demo user: at the demo prices it
     * is about 87% stocks and 13% bonds, so a 60/30/10 target needs rebalancing.
     *
     * @return the demo portfolio
     */
    public static Portfolio demoPortfolio() {
        Security apple = new Security("AAPL", "Apple Inc.", AssetClass.STOCK);
        Security microsoft = new Security("MSFT", "Microsoft Corp.", AssetClass.STOCK);
        Security bonds = new Security("BND", "Vanguard Total Bond Market ETF", AssetClass.BOND);
        Portfolio portfolio = new Portfolio("demo-portfolio", DEMO_USER, "Demo Portfolio");
        LocalDate date = LocalDate.of(2026, 1, 5);
        portfolio.addTransaction(new Transaction("demo-1", apple, TransactionType.BUY, 30, 150, date));
        portfolio.addTransaction(new Transaction("demo-2", microsoft, TransactionType.BUY, 10, 300, date));
        portfolio.addTransaction(new Transaction("demo-3", bonds, TransactionType.BUY, 20, 75, date));
        return portfolio;
    }

    /**
     * A price source with fixed prices for the demo portfolio. Any other
     * ticker is reported as unavailable, so its last traded price is used.
     *
     * @return the demo price source
     */
    public static RebalanceStockDataAccessInterface demoPrices() {
        return ticker -> {
            Double price = DEMO_PRICES.get(ticker);
            if (price == null) {
                throw new PriceUnavailableException("No demo price for " + ticker);
            }
            return price;
        };
    }
}
