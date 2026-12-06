package use_case.dashboard;

import entity.Portfolio;
import entity.Transaction;
import use_case.PortfolioDataAccessException;
import use_case.PortfolioQuoteCurrency;
import use_case.PortfolioRepository;

/**
 * UC2 Portfolio Dashboard: deletes a transaction the user entered by mistake, then reports the
 * updated dashboard.
 *
 * <p>It reports through the same output boundary as {@link AddTransactionInteractor} and {@link
 * LoadDashboardInteractor}, so one presenter and one view show every dashboard result.
 *
 * <p>Error cases: nobody logged in, the transaction no longer exists, deleting a buy whose shares a
 * later sell needs, and a failure to load or save the portfolio.
 */
public class DeleteTransactionInteractor implements DeleteTransactionInputBoundary {
  private final PortfolioRepository portfolioRepository;
  private final DashboardStockDataAccessInterface stockDataAccess;
  private final AddTransactionOutputBoundary presenter;

  /**
   * Creates the interactor.
   *
   * @param portfolioRepository where portfolios are loaded and saved
   * @param stockDataAccess where current prices come from
   * @param presenter receives the updated dashboard or an error
   */
  public DeleteTransactionInteractor(
      PortfolioRepository portfolioRepository,
      DashboardStockDataAccessInterface stockDataAccess,
      AddTransactionOutputBoundary presenter) {
    this.portfolioRepository = portfolioRepository;
    this.stockDataAccess = stockDataAccess;
    this.presenter = presenter;
  }

  @Override
  public void execute(DeleteTransactionInputData inputData) {
    String username = inputData.getUsername() == null ? "" : inputData.getUsername().trim();
    if (username.isEmpty()) {
      presenter.prepareFailView("Please log in to delete transactions.");
      return;
    }

    Portfolio portfolio;
    // Same lock as adding a trade, so a delete and an add cannot overwrite each other.
    synchronized (portfolioRepository) {
      portfolio = deleteAndSave(username, inputData.getTransactionId());
    }
    if (portfolio == null) {
      return;
    }

    if (PortfolioQuoteCurrency.mixesMarkets(
        portfolio.getHoldings().stream().map(holding -> holding.getSecurity().getTicker()))) {
      presenter.prepareSuccessView(DashboardSummaryBuilder.mixedMarkets(portfolio));
    } else if (portfolio.getTransactions().isEmpty()) {
      presenter.prepareSuccessView(DashboardSummaryBuilder.empty());
    } else {
      presenter.prepareSuccessView(DashboardSummaryBuilder.build(portfolio, stockDataAccess));
    }
  }

  /** Removes the transaction and saves; returns null after reporting any failure. */
  private Portfolio deleteAndSave(String username, String transactionId) {
    Portfolio portfolio;
    try {
      portfolio = portfolioRepository.findByOwner(username);
    } catch (PortfolioDataAccessException e) {
      presenter.prepareFailView("Could not load your portfolio. Please try again.");
      return null;
    }
    Transaction target = find(portfolio, transactionId);
    if (target == null) {
      presenter.prepareFailView("That transaction no longer exists. Refresh and try again.");
      return null;
    }

    try {
      portfolio.removeTransaction(transactionId);
    } catch (IllegalArgumentException e) {
      String ticker = target.getSecurity().getTicker();
      presenter.prepareFailView(
          "Can't delete this buy: your later sells of "
              + ticker
              + " need those shares. Delete the sell first.");
      return null;
    }

    try {
      portfolioRepository.save(portfolio);
    } catch (PortfolioDataAccessException e) {
      presenter.prepareFailView("Could not save your portfolio. Please try again.");
      return null;
    }
    return portfolio;
  }

  private static Transaction find(Portfolio portfolio, String transactionId) {
    if (portfolio == null || transactionId == null) {
      return null;
    }
    for (Transaction t : portfolio.getTransactions()) {
      if (transactionId.equals(t.getId())) {
        return t;
      }
    }
    return null;
  }
}
