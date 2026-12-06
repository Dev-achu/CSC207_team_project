package use_case.dashboard;

import entity.AssetClass;
import entity.Portfolio;
import entity.Security;
import entity.Transaction;
import entity.TransactionType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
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
 * <p>Error cases: missing or unknown ticker, a ticker that cannot be checked right now (the real
 * reason is shown), an unknown asset class, a trade dated in the future, selling (or withdrawing)
 * more than was owned on the trade date or more than later sells leave room for, non-positive
 * quantity or price, and a failed price fetch (handled by falling back to the last traded price
 * rather than failing).
 */
public class AddTransactionInteractor implements AddTransactionInputBoundary {
  private static final double QUANTITY_EPSILON = 1e-9;

  private final PortfolioRepository portfolioRepository;
  private final DashboardStockDataAccessInterface stockDataAccess;
  private final AddTransactionOutputBoundary presenter;
  private final Clock clock;

  /** Creates a new {@code AddTransactionInteractor} that uses today's date on this computer. */
  public AddTransactionInteractor(
      PortfolioRepository portfolioRepository,
      DashboardStockDataAccessInterface stockDataAccess,
      AddTransactionOutputBoundary presenter) {
    this(portfolioRepository, stockDataAccess, presenter, Clock.systemDefaultZone());
  }

  /**
   * Creates a new {@code AddTransactionInteractor} with a fixed clock, so tests can control what
   * "today" is when checking for future trade dates.
   *
   * @param portfolioRepository where portfolios are loaded and saved
   * @param stockDataAccess where securities and prices come from
   * @param presenter receives the result
   * @param clock decides today's date
   */
  public AddTransactionInteractor(
      PortfolioRepository portfolioRepository,
      DashboardStockDataAccessInterface stockDataAccess,
      AddTransactionOutputBoundary presenter,
      Clock clock) {
    this.portfolioRepository = portfolioRepository;
    this.stockDataAccess = stockDataAccess;
    this.presenter = presenter;
    this.clock = clock;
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
    if (!cash && (inputData.getTicker() == null || inputData.getTicker().isBlank())) {
      presenter.prepareFailView("Please enter a ticker, like AAPL.");
      return;
    }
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
    if (inputData.getDate().isAfter(LocalDate.now(clock))) {
      presenter.prepareFailView("Trade date can't be in the future.");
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
      Security found;
      try {
        found = stockDataAccess.findSecurity(ticker);
      } catch (PriceUnavailableException failure) {
        // The ticker may be fine; the data source just could not answer (e.g. API limit reached).
        presenter.prepareFailView(
            "Could not check " + ticker + " right now. " + failure.getMessage());
        return;
      }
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
      presenter.prepareSuccessView(DashboardSummaryBuilder.mixedMarkets(portfolio));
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

    // 4. A user cannot sell shares (or withdraw cash) they did not own on the trade date, and a
    // back-dated sell must not take shares that a later sell already used.
    if (inputData.getType() == TransactionType.SELL) {
      LocalDate date = inputData.getDate();
      double sellable = portfolio.getQuantitySellableOn(ticker, date);
      if (inputData.getQuantity() > sellable + QUANTITY_EPSILON) {
        if (security.isCash()) {
          presenter.prepareFailView(cashFailure(portfolio, ticker, date, inputData.getQuantity()));
        } else {
          presenter.prepareFailView(sellFailure(portfolio, ticker, date, inputData.getQuantity()));
        }
        return null;
      }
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

  /** Explains why a withdrawal was refused, mentioning the date only when it matters. */
  private static String cashFailure(
      Portfolio portfolio, String ticker, LocalDate date, double amount) {
    double available = portfolio.getQuantitySellableOn(ticker, date);
    double balance = portfolio.getQuantityOwned(ticker);
    if (Math.abs(available - balance) <= QUANTITY_EPSILON) {
      return String.format(
          Locale.CANADA, "Cannot withdraw $%,.2f: you only have $%,.2f in cash.", amount, balance);
    }
    return String.format(
        Locale.CANADA,
        "Cannot withdraw $%,.2f on %s: only $%,.2f of your cash was available then.",
        amount,
        date,
        available);
  }

  /** Explains why a sell was refused, in terms of what the user owned on the trade date. */
  private static String sellFailure(
      Portfolio portfolio, String ticker, LocalDate date, double quantity) {
    String attempt =
        "Cannot sell " + formatQuantity(quantity) + " " + ticker + " on " + date + ": ";
    double ownedThen = portfolio.getQuantityOwnedOn(ticker, date);
    if (quantity > ownedThen + QUANTITY_EPSILON) {
      return attempt + "you only owned " + formatQuantity(ownedThen) + " on that date.";
    }
    return attempt
        + "your later sells already use those shares (you can sell at most "
        + formatQuantity(portfolio.getQuantitySellableOn(ticker, date))
        + " on that date).";
  }

  /**
   * Formats a share count for a message without scientific notation or floating-point noise, e.g.
   * 10, 2.5 or 0.0000001.
   */
  static String formatQuantity(double quantity) {
    return BigDecimal.valueOf(quantity)
        .setScale(8, RoundingMode.HALF_UP)
        .stripTrailingZeros()
        .toPlainString();
  }
}
