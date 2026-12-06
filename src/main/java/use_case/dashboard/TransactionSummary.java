package use_case.dashboard;

import java.time.LocalDate;

/**
 * One past trade, as the dashboard's transaction history shows it. Part of the output data, so the
 * presenter never needs to touch entities.
 */
public class TransactionSummary {
  private final String id;
  private final LocalDate date;
  private final String type;
  private final String ticker;
  private final double quantity;
  private final double price;

  /**
   * Creates a summary of one trade.
   *
   * @param id the transaction's id, used to delete it
   * @param date the trade date
   * @param type "BUY" or "SELL"
   * @param ticker the security's ticker
   * @param quantity the number of shares
   * @param price the price per share
   */
  public TransactionSummary(
      String id, LocalDate date, String type, String ticker, double quantity, double price) {
    this.id = id;
    this.date = date;
    this.type = type;
    this.ticker = ticker;
    this.quantity = quantity;
    this.price = price;
  }

  public String getId() {
    return id;
  }

  public LocalDate getDate() {
    return date;
  }

  public String getType() {
    return type;
  }

  public String getTicker() {
    return ticker;
  }

  public double getQuantity() {
    return quantity;
  }

  public double getPrice() {
    return price;
  }

  /** Returns quantity times price: what the trade cost (buy) or brought in (sell). */
  public double getTotal() {
    return quantity * price;
  }
}
