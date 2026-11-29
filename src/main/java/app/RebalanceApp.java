package app;

import data_access.InMemoryPortfolioRepository;
import entity.AssetClass;
import entity.Portfolio;
import entity.Security;
import entity.Transaction;
import entity.TransactionType;
import interface_adapter.rebalance.RebalanceController;
import interface_adapter.rebalance.RebalancePresenter;
import interface_adapter.rebalance.RebalanceViewModel;
import use_case.PortfolioRepository;
import use_case.rebalance.RebalanceInteractor;
import use_case.rebalance.RebalanceStockDataAccessInterface;
import view.RebalanceView;

import java.io.PrintStream;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Wires together the UC5 Rebalancing Planner (no GUI) and runs a console demo
 * with an in-memory portfolio and fixed prices, so it works without an API key.
 * The main application can call {@link #createView} with the shared
 * {@code AlphaVantageStockDataAccess} and portfolio repository instead.
 */
public final class RebalanceApp {

    private RebalanceApp() {
    }

    /**
     * Builds the UC5 objects and connects them (Clean Architecture wiring).
     *
     * @param portfolios the shared portfolio repository (the same one UC2 saves to)
     * @param prices     the source of current prices, e.g. AlphaVantageStockDataAccess
     * @param out        where the text view prints
     * @return the view, ready to receive requests
     */
    public static RebalanceView createView(PortfolioRepository portfolios,
                                           RebalanceStockDataAccessInterface prices, PrintStream out) {
        RebalanceViewModel viewModel = new RebalanceViewModel();
        RebalancePresenter presenter = new RebalancePresenter(viewModel);
        RebalanceInteractor interactor = new RebalanceInteractor(portfolios, prices, presenter);
        RebalanceController controller = new RebalanceController(interactor);
        return new RebalanceView(viewModel, controller, out);
    }

    /** Runs a demo: a stock-heavy portfolio is rebalanced to 60% stocks, 30% bonds, 10% cash. */
    public static void main(String[] args) {
        Security apple = new Security("AAPL", "Apple Inc.", AssetClass.STOCK);
        Security microsoft = new Security("MSFT", "Microsoft Corp.", AssetClass.STOCK);
        Security bonds = new Security("BND", "Vanguard Total Bond Market ETF", AssetClass.BOND);
        Portfolio portfolio = new Portfolio("demo-portfolio", "demo", "Demo Portfolio");
        LocalDate date = LocalDate.of(2026, 1, 5);
        portfolio.addTransaction(new Transaction("t1", apple, TransactionType.BUY, 30, 150, date));
        portfolio.addTransaction(new Transaction("t2", microsoft, TransactionType.BUY, 10, 300, date));
        portfolio.addTransaction(new Transaction("t3", bonds, TransactionType.BUY, 20, 75, date));
        InMemoryPortfolioRepository repository = new InMemoryPortfolioRepository();
        repository.save(portfolio);

        Map<String, Double> demoPrices = Map.of("AAPL", 200.0, "MSFT", 400.0, "BND", 75.0);
        RebalanceView view = createView(repository, demoPrices::get, System.out);

        Map<String, Double> targets = new LinkedHashMap<>();
        targets.put("STOCK", 60.0);
        targets.put("BOND", 30.0);
        targets.put("CASH", 10.0);
        view.requestPlan("demo", targets, 5.0);
    }
}
