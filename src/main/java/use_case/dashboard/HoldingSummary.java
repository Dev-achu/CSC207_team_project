package use_case.dashboard;

/**
 * One row of the dashboard: a holding with the price used to value it. Part of the output data, so
 * the presenter never needs to touch entities.
 */
public class HoldingSummary {
  private final String ticker;
  private final String assetClass;
  private final double quantity;
  private final double price;
  private final double marketValue;
  private final double averageCost;

  /**
   * Creates a summary whose average cost is unknown; it is treated as the current price, so the
   * gain is 0.
   */
  public HoldingSummary(
      String ticker, String assetClass, double quantity, double price, double marketValue) {
    this(ticker, assetClass, quantity, price, marketValue, price);
  }

  /**
   * Creates a summary of one holding.
   *
   * @param ticker the security's ticker
   * @param assetClass the asset class name, e.g. "STOCK"
   * @param quantity the number of shares held
   * @param price the price per share used to value the holding
   * @param marketValue quantity times price
   * @param averageCost the average price paid per share
   */
  public HoldingSummary(
      String ticker,
      String assetClass,
      double quantity,
      double price,
      double marketValue,
      double averageCost) {
    this.ticker = ticker;
    this.assetClass = assetClass;
    this.quantity = quantity;
    this.price = price;
    this.marketValue = marketValue;
    this.averageCost = averageCost;
  }

  public String getTicker() {
    return ticker;
  }

  public String getAssetClass() {
    return assetClass;
  }

  public double getQuantity() {
    return quantity;
  }

  public double getPrice() {
    return price;
  }

  public double getMarketValue() {
    return marketValue;
  }

  public double getAverageCost() {
    return averageCost;
  }

  /** Returns what the shares still held cost to buy: quantity times average cost. */
  public double getCostBasis() {
    return quantity * averageCost;
  }

  /** Returns the unrealized gain (negative for a loss): market value minus cost basis. */
  public double getGain() {
    return marketValue - getCostBasis();
  }

  /**
   * Returns the gain as a fraction of the cost basis (0.25 means +25%), or 0 if it cost nothing.
   */
  public double getGainFraction() {
    double cost = getCostBasis();
    return cost == 0 ? 0 : getGain() / cost;
  }
}
