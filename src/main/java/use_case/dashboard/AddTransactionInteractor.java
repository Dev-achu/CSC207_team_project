package use_case.dashboard;

import entity.AssetClass;
import entity.Portfolio;
import entity.Security;
import entity.Transaction;
import entity.TransactionType;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Stream;
import use_case.PortfolioDataAccessException;
import use_case.PortfolioQuoteCurrency;
import use_case.PortfolioRepository;

/**
 * UC2 Portfolio Dashboard: adds a buy or sell transaction to the user's portfolio, then reports the
 * portfolio's total value and allocation by asset class.
 *
 * <p>The user may choose the asset class (for example to record a commodity fund), or leave it to
 * be detected from the ticker. Cash is a special case: it needs no ticker lookup, its quantity is a
 * dollar amount, and its price is always $1, so a BUY is a deposit and a SELL is a withdrawal.
 *
 * <p>Error cases: unknown ticker or asset class, selling (or withdrawing) more than is owned,
 * non-positive quantity or price, and a failed price fetch (handled by falling back to the last
 * traded price rather than failing).
 */
public class AddTransactionInteractor implements AddTransactionInputBoundary {
  private static final double QUANTITY_EPSILON = 1e-9;

  private final PortfolioRepository portfolioRepository;
  private final DashboardStockDataAccessInterface stockDataAccess;
  private final AddTransactionOutputBoundary presenter;

  /** Creates a new {@code AddTransactionInteractor}. */
  public AddTransactionInteractor(
      PortfolioRepository portfolioRepository,
      DashboardStockDataAccessInterface stockDataAccess,
      AddTransactionOutputBoundary presenter) {
    this.portfolioRepository = portfolioRepository;
    this.stockDataAccess = stockDataAccess;
    this.presenter = presenter;
  }

  @Override
  public void execute(AddTransactionInputData inputData) {
    // 1. Check the simple input rules before touching any data.
    if (inputData.getType() == null) {
      presenter.prepareFailView("Select a transaction type.");
      return;
    }
    AssetClass chosenClass;
    try {
      chosenClass = parseAssetClass(inputData.getAssetClass());
    } catch (IllegalArgumentException e) {
      presenter.prepareFailView(
          "Unknown asset class: "
              + inputData.getAssetClass()
              + ". Use one of STOCK, BOND, COMMODITY, CASH.");
      return;
    }
    boolean cash = chosenClass == AssetClass.CASH || Security.isCashTicker(inputData.getTicker());
    if (!Double.isFinite(inputData.getQuantity()) || inputData.getQuantity() <= 0) {
      presenter.prepareFailView(
          cash ? "Amount must be greater than 0." : "Quantity must be greater than 0.");
      return;
    }
    if (!cash && (!Double.isFinite(inputData.getPrice()) || inputData.getPrice() <= 0)) {
      presenter.prepareFailView("Price must be greater than 0.");
      return;
    }
    if (inputData.getDate() == null) {
      presenter.prepareFailView("Please enter a trade date.");
      return;
    }
    String username = inputData.getUsername() == null ? "" : inputData.getUsername().trim();
    if (username.isEmpty()) {
      presenter.prepareFailView("Please log in to add transactions.");
      return;
    }

    // 2. Work out the security: cash needs no lookup; anything else is looked up by ticker.
    Security security;
    double price;
    if (cash) {
      security = Security.cash();
      price = Security.CASH_PRICE;
    } else {
      String ticker =
          inputData.getTicker() == null
              ? ""
              : inputData.getTicker().strip().toUpperCase(Locale.ROOT);
      Security found = stockDataAccess.findSecurity(ticker);
      if (found == null) {
        presenter.prepareFailView("Unknown ticker: " + ticker);
        return;
      }
      // The user may say what a security is (e.g. a commodity fund the app would call a stock).
      security =
          chosenClass == null || chosenClass == found.getAssetClass()
              ? found
              : new Security(found.getTicker(), found.getName(), chosenClass);
      price = inputData.getPrice();
    }
    String ticker = security.getTicker();

    Portfolio portfolio;
    // Both purchase entry points share this repository. Serialize their read-modify-save sequence.
    synchronized (portfolioRepository) {
      portfolio = recordTrade(username, inputData, ticker, security, price);
    }
    if (portfolio == null) {
      return;
    }

    // Price holdings after saving so network calls do not hold the repository lock.
    if (PortfolioQuoteCurrency.mixesMarkets(
        portfolio.getHoldings().stream().map(holding -> holding.getSecurity().getTicker()))) {
      presenter.prepareSuccessView(DashboardSummaryBuilder.mixedMarkets());
    } else {
      presenter.prepareSuccessView(DashboardSummaryBuilder.build(portfolio, stockDataAccess));
    }
  }

  /** Loads, checks, and saves one trade while the caller owns the shared repository lock. */
  private Portfolio recordTrade(
      String username,
      AddTransactionInputData inputData,
      String ticker,
      Security security,
      double price) {
    Portfolio portfolio;
    try {
      portfolio = portfolioRepository.findByOwner(username);
    } catch (PortfolioDataAccessException e) {
      presenter.prepareFailView("Could not load your portfolio. Please try again.");
      return null;
    }
    if (portfolio == null) {
      portfolio = new Portfolio(UUID.randomUUID().toString(), username, "My Portfolio");
    }

    // 4. A user cannot sell shares they do not own.
    if (inputData.getType() == TransactionType.SELL
        && inputData.getQuantity() > portfolio.getQuantityOwned(ticker) + QUANTITY_EPSILON) {
      if (security.isCash()) {
        presenter.prepareFailView(
            String.format(
                Locale.CANADA,
                "Cannot withdraw $%,.2f: you only have $%,.2f in cash.",
                inputData.getQuantity(),
                portfolio.getQuantityOwned(ticker)));
        return null;
      }
      presenter.prepareFailView(
          "Cannot sell "
              + formatQuantity(inputData.getQuantity())
              + " "
              + ticker
              + ": you only own "
              + formatQuantity(portfolio.getQuantityOwned(ticker))
              + ".");
      return null;
    }

    if (inputData.getType() == TransactionType.BUY
        && PortfolioQuoteCurrency.mixesMarkets(
            Stream.concat(
                portfolio.getHoldings().stream().map(holding -> holding.getSecurity().getTicker()),
                Stream.of(security.getTicker())))) {
      presenter.prepareFailView(PortfolioQuoteCurrency.MIXED_MARKETS);
      return null;
    }

    // 5. Record the transaction and save.
    Transaction transaction =
        new Transaction(
            UUID.randomUUID().toString(),
            security,
            inputData.getType(),
            inputData.getQuantity(),
            price,
            inputData.getDate());
    portfolio.addTransaction(transaction);
    try {
      portfolioRepository.save(portfolio);
    } catch (PortfolioDataAccessException e) {
      presenter.prepareFailView("Could not save this transaction. Please try again.");
      return null;
    }

    return portfolio;
  }

  /**
   * Converts the user's asset class choice to an asset class.
   *
   * @param name "STOCK", "BOND", "COMMODITY" or "CASH" in any case, or blank to detect it
   * @return the asset class, or null to detect it from the ticker
   * @throws IllegalArgumentException if the name is not an asset class
   */
  private static AssetClass parseAssetClass(String name) {
    if (name == null || name.isBlank()) {
      return null;
    }
    return AssetClass.valueOf(name.strip().toUpperCase(Locale.ROOT));
  }

  /** Shows whole numbers without ".0", e.g. 10 instead of 10.0. */
  private static String formatQuantity(double quantity) {
    if (quantity == Math.floor(quantity)) {
      return String.valueOf((long) quantity);
    }
    return String.valueOf(quantity);
  }
}
