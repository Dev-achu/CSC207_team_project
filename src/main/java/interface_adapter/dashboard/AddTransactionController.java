package interface_adapter.dashboard;

import entity.TransactionType;
import java.time.LocalDate;
import use_case.dashboard.AddTransactionInputBoundary;
import use_case.dashboard.AddTransactionInputData;

/**
 * Receives "add transaction" requests from the View, packages them as input data, and starts the
 * Portfolio Dashboard use case.
 */
public class AddTransactionController {
  private final AddTransactionInputBoundary addTransactionInteractor;

  /** Creates a new {@code AddTransactionController}. */
  public AddTransactionController(AddTransactionInputBoundary addTransactionInteractor) {
    this.addTransactionInteractor = addTransactionInteractor;
  }

  /**
   * Adds a transaction for the logged-in user.
   *
   * @param username the logged-in user's username
   * @param ticker the ticker typed by the user
   * @param type "BUY" or "SELL" (any case)
   * @param quantity the number of shares
   * @param price the price per share
   * @param date the trade date
   */
  public void execute(
      String username, String ticker, String type, double quantity, double price, LocalDate date) {
    execute(username, ticker, type, quantity, price, date, "");
  }

  /**
   * Adds a transaction whose asset class the user chose, such as a commodity or a cash deposit.
   *
   * @param username the logged-in user's username
   * @param ticker the ticker typed by the user (ignored for cash)
   * @param type "BUY" or "SELL" (any case); for cash, BUY deposits and SELL withdraws
   * @param quantity the number of shares, or the dollar amount for cash
   * @param price the price per share (ignored for cash)
   * @param date the trade date
   * @param assetClass "STOCK", "BOND", "COMMODITY" or "CASH", or "" to detect it from the ticker
   */
  public void execute(
      String username,
      String ticker,
      String type,
      double quantity,
      double price,
      LocalDate date,
      String assetClass) {
    TransactionType transactionType = TransactionType.valueOf(type.trim().toUpperCase());
    AddTransactionInputData inputData =
        new AddTransactionInputData(
            username, ticker, transactionType, quantity, price, date, assetClass);
    addTransactionInteractor.execute(inputData);
  }
}
