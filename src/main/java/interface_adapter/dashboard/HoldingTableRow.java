package interface_adapter.dashboard;

/**
 * One row of the dashboard's holdings table, with every cell already formatted for display (e.g.
 * "$1,500.00").
 */
public class HoldingTableRow {
  private final String ticker;
  private final String assetClass;
  private final String shares;
  private final String price;
  private final String marketValue;
  private final String averageCost;
  private final String gainLoss;

  /** Creates a row without cost information (average cost and gain shown as "-"). */
  public HoldingTableRow(
      String ticker, String assetClass, String shares, String price, String marketValue) {
    this(ticker, assetClass, shares, price, marketValue, "-", "-");
  }

  /**
   * Creates a row with every cell formatted for display.
   *
   * @param ticker e.g. "AAPL"
   * @param assetClass e.g. "STOCK"
   * @param shares e.g. "1,250.5"
   * @param price the current price per share, e.g. "$190.00"
   * @param marketValue e.g. "$2,090.00"
   * @param averageCost the average price paid per share, e.g. "$150.00"
   * @param gainLoss the unrealized gain or loss, e.g. "+$440.00 (+26.7%)"
   */
  public HoldingTableRow(
      String ticker,
      String assetClass,
      String shares,
      String price,
      String marketValue,
      String averageCost,
      String gainLoss) {
    this.ticker = ticker;
    this.assetClass = assetClass;
    this.shares = shares;
    this.price = price;
    this.marketValue = marketValue;
    this.averageCost = averageCost;
    this.gainLoss = gainLoss;
  }

  public String getTicker() {
    return ticker;
  }

  public String getAssetClass() {
    return assetClass;
  }

  public String getShares() {
    return shares;
  }

  public String getPrice() {
    return price;
  }

  public String getMarketValue() {
    return marketValue;
  }

  public String getAverageCost() {
    return averageCost;
  }

  /** Returns the gain or loss, starting with "+" for a gain and "-" for a loss. */
  public String getGainLoss() {
    return gainLoss;
  }
}
