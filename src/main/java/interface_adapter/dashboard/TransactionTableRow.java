package interface_adapter.dashboard;

/**
 * One row of the dashboard's transaction history, with every cell already formatted for display.
 * The id is not shown; the View passes it back to delete the transaction.
 */
public class TransactionTableRow {
  private final String id;
  private final String date;
  private final String type;
  private final String ticker;
  private final String shares;
  private final String price;
  private final String total;

  /**
   * Creates a row.
   *
   * @param id the transaction's id
   * @param date e.g. "2026-12-05"
   * @param type "BUY" or "SELL"
   * @param ticker e.g. "AAPL"
   * @param shares e.g. "10"
   * @param price e.g. "$190.00"
   * @param total e.g. "$1,900.00"
   */
  public TransactionTableRow(
      String id,
      String date,
      String type,
      String ticker,
      String shares,
      String price,
      String total) {
    this.id = id;
    this.date = date;
    this.type = type;
    this.ticker = ticker;
    this.shares = shares;
    this.price = price;
    this.total = total;
  }

  public String getId() {
    return id;
  }

  public String getDate() {
    return date;
  }

  public String getType() {
    return type;
  }

  public String getTicker() {
    return ticker;
  }

  public String getShares() {
    return shares;
  }

  public String getPrice() {
    return price;
  }

  public String getTotal() {
    return total;
  }
}
