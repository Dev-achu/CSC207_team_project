package use_case.dashboard;

import entity.TransactionType;
import java.time.LocalDate;

/**
 * The input for adding a transaction: created by the controller and passed to the interactor
 * through the input boundary.
 */
public class AddTransactionInputData {
  private final String username;
  private final String ticker;
  private final TransactionType type;
  private final double quantity;
  private final double price;
  private final LocalDate date;
  private final String assetClass;

  /** Creates input data whose asset class is detected from the ticker. */
  public AddTransactionInputData(
      String username,
      String ticker,
      TransactionType type,
      double quantity,
      double price,
      LocalDate date) {
    this(username, ticker, type, quantity, price, date, "");
  }

  /**
   * Creates input data with an asset class chosen by the user.
   *
   * @param username the logged-in user's username
   * @param ticker the ticker typed by the user (ignored for cash)
   * @param type BUY (or deposit, for cash) or SELL (or withdraw, for cash)
   * @param quantity the number of shares, or the dollar amount for cash
   * @param price the price per share (ignored for cash, which is always $1)
   * @param date the trade date
   * @param assetClass "STOCK", "BOND", "COMMODITY" or "CASH", or "" to detect it from the ticker
   */
  public AddTransactionInputData(
      String username,
      String ticker,
      TransactionType type,
      double quantity,
      double price,
      LocalDate date,
      String assetClass) {
    this.username = username;
    this.ticker = ticker;
    this.type = type;
    this.quantity = quantity;
    this.price = price;
    this.date = date;
    this.assetClass = assetClass == null ? "" : assetClass;
  }

  public String getUsername() {
    return username;
  }

  public String getTicker() {
    return ticker;
  }

  public TransactionType getType() {
    return type;
  }

  public double getQuantity() {
    return quantity;
  }

  public double getPrice() {
    return price;
  }

  public LocalDate getDate() {
    return date;
  }

  /** Returns the asset class the user chose, or "" to detect it from the ticker. */
  public String getAssetClass() {
    return assetClass;
  }
}
