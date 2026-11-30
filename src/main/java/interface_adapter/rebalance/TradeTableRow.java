package interface_adapter.rebalance;

/**
 * One suggested trade in the rebalancing screen's trade tables, with every
 * cell already formatted for display.
 */
public class TradeTableRow {
    private final String side;
    private final String ticker;
    private final String assetClass;
    private final String shares;
    private final String amount;

    /**
     * Creates a row.
     *
     * @param side       "BUY" or "SELL"
     * @param ticker     the ticker, or "" for an asset-class-level trade
     * @param assetClass the asset class name, e.g. "STOCK"
     * @param shares     the number of shares, e.g. "6.6667", or "" for an asset-class-level trade
     * @param amount     the dollar amount, e.g. "$1,000.00"
     */
    public TradeTableRow(String side, String ticker, String assetClass, String shares, String amount) {
        this.side = side;
        this.ticker = ticker;
        this.assetClass = assetClass;
        this.shares = shares;
        this.amount = amount;
    }

    public String getSide() {
        return side;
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

    public String getAmount() {
        return amount;
    }
}
