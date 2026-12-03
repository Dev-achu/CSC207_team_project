package use_case.dashboard;

import entity.Portfolio;
import use_case.PortfolioDataAccessException;
import use_case.PortfolioRepository;
import use_case.PortfolioQuoteCurrency;

/**
 * UC2 Portfolio Dashboard: shows a user's current total value and allocation
 * without adding a transaction. Used when the dashboard first opens.
 *
 * <p>A user with no portfolio yet sees an empty dashboard (a total of $0),
 * not an error. A price that cannot be fetched falls back to the last traded
 * price, the same as when adding a transaction.</p>
 *
 * <p>It reports through the same output boundary as {@link AddTransactionInteractor},
 * so one presenter and one view show both results.</p>
 */
public class LoadDashboardInteractor implements LoadDashboardInputBoundary {
    private final PortfolioRepository portfolioRepository;
    private final DashboardStockDataAccessInterface stockDataAccess;
    private final AddTransactionOutputBoundary presenter;

    public LoadDashboardInteractor(PortfolioRepository portfolioRepository,
                                   DashboardStockDataAccessInterface stockDataAccess,
                                   AddTransactionOutputBoundary presenter) {
        this.portfolioRepository = portfolioRepository;
        this.stockDataAccess = stockDataAccess;
        this.presenter = presenter;
    }

    @Override
    public void execute(LoadDashboardInputData inputData) {
        // 1. Someone must be logged in.
        String username = inputData.getUsername() == null ? "" : inputData.getUsername().trim();
        if (username.isEmpty()) {
            presenter.prepareFailView("Please log in to see your dashboard.");
            return;
        }

        // 2. Load the portfolio; a user without one yet gets an empty dashboard.
        Portfolio portfolio;
        try {
            portfolio = portfolioRepository.findByOwner(username);
        } catch (PortfolioDataAccessException e) {
            presenter.prepareFailView("Could not load your portfolio. Please try again.");
            return;
        }
        if (portfolio == null || portfolio.getHoldings().isEmpty()) {
            presenter.prepareSuccessView(DashboardSummaryBuilder.empty());
            return;
        }

        // 3. Price every holding and send the dashboard to the presenter.
        if (PortfolioQuoteCurrency.mixesMarkets(portfolio.getHoldings().stream()
                .map(holding -> holding.getSecurity().getTicker()))) {
            presenter.prepareSuccessView(DashboardSummaryBuilder.mixedMarkets());
            return;
        }
        presenter.prepareSuccessView(DashboardSummaryBuilder.build(portfolio, stockDataAccess));
    }
}
