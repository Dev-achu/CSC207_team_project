package use_case.dashboard;

import entity.Portfolio;
import entity.Security;
import entity.Transaction;
import entity.TransactionType;
import use_case.PortfolioDataAccessException;
import use_case.PortfolioRepository;

import java.util.UUID;

/**
 * UC2 Portfolio Dashboard: adds a buy or sell transaction to the user's
 * portfolio, then reports the portfolio's total value and allocation by
 * asset class.
 *
 * <p>Error cases: unknown ticker, selling more than is owned, non-positive
 * quantity or price, and a failed price fetch (handled by falling back to the
 * last traded price rather than failing).</p>
 */
public class AddTransactionInteractor implements AddTransactionInputBoundary {
    private final PortfolioRepository portfolioRepository;
    private final DashboardStockDataAccessInterface stockDataAccess;
    private final AddTransactionOutputBoundary presenter;

    public AddTransactionInteractor(PortfolioRepository portfolioRepository,
                                    DashboardStockDataAccessInterface stockDataAccess,
                                    AddTransactionOutputBoundary presenter) {
        this.portfolioRepository = portfolioRepository;
        this.stockDataAccess = stockDataAccess;
        this.presenter = presenter;
    }

    @Override
    public void execute(AddTransactionInputData inputData) {
        // 1. Check the simple input rules before touching any data.
        if (inputData.getQuantity() <= 0) {
            presenter.prepareFailView("Quantity must be greater than 0.");
            return;
        }
        if (inputData.getPrice() <= 0) {
            presenter.prepareFailView("Price must be greater than 0.");
            return;
        }
        if (inputData.getDate() == null) {
            presenter.prepareFailView("Please enter a trade date.");
            return;
        }

        // 2. Look up the ticker.
        String ticker = inputData.getTicker() == null ? "" : inputData.getTicker().trim().toUpperCase();
        Security security = stockDataAccess.findSecurity(ticker);
        if (security == null) {
            presenter.prepareFailView("Unknown ticker: " + ticker);
            return;
        }

        // 3. Load the user's portfolio, or start a new one.
        Portfolio portfolio;
        try {
            portfolio = portfolioRepository.findByOwner(inputData.getUsername());
        } catch (PortfolioDataAccessException e) {
            presenter.prepareFailView("Could not load your portfolio. Please try again.");
            return;
        }
        if (portfolio == null) {
            portfolio = new Portfolio(UUID.randomUUID().toString(), inputData.getUsername(), "My Portfolio");
        }

        // 4. A user cannot sell shares they do not own.
        if (inputData.getType() == TransactionType.SELL
                && inputData.getQuantity() > portfolio.getQuantityOwned(ticker)) {
            presenter.prepareFailView("Cannot sell " + formatQuantity(inputData.getQuantity()) + " " + ticker
                    + ": you only own " + formatQuantity(portfolio.getQuantityOwned(ticker)) + ".");
            return;
        }

        // 5. Record the transaction and save.
        Transaction transaction = new Transaction(UUID.randomUUID().toString(), security,
                inputData.getType(), inputData.getQuantity(), inputData.getPrice(), inputData.getDate());
        portfolio.addTransaction(transaction);
        try {
            portfolioRepository.save(portfolio);
        } catch (PortfolioDataAccessException e) {
            presenter.prepareFailView("Could not save this transaction. Please try again.");
            return;
        }

        // 6. Price every holding and send the updated dashboard to the presenter.
        presenter.prepareSuccessView(DashboardSummaryBuilder.build(portfolio, stockDataAccess));
    }

    /** Shows whole numbers without ".0", e.g. 10 instead of 10.0. */
    private static String formatQuantity(double quantity) {
        if (quantity == Math.floor(quantity)) {
            return String.valueOf((long) quantity);
        }
        return String.valueOf(quantity);
    }
}