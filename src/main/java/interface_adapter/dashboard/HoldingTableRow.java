package interface_adapter.dashboard;

/**
 * One row of the dashboard's holdings table, with every cell already
 * formatted for display (e.g. "$1,500.00").
 */
public class HoldingTableRow {
    private final String ticker;
    private final String assetClass;
    private final String shares;
    private final String price;
    private final String marketValue;

    public HoldingTableRow(String ticker, String assetClass, String shares, String price, String marketValue) {
        this.ticker = ticker;
        this.assetClass = assetClass;
        this.shares = shares;
        this.price = price;
        this.marketValue = marketValue;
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
}
