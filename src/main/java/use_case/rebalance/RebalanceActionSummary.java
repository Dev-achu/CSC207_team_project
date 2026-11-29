package use_case.rebalance;

/**
 * One trade of the plan as plain values, so the presenter never needs to
 * touch entities. Created by the interactor from a {@code RebalanceAction}.
 */
public class RebalanceActionSummary {
    private final String assetClass;
    private final String ticker;
    private final String side;
    private final double amount;
    private final double quantity;

    /**
     * Creates a summary.
     *
     * @param assetClass the asset class name, e.g. "STOCK"
     * @param ticker     the ticker for a holding-level trade, or "" for an asset-class-level trade
     * @param side       "BUY" or "SELL"
     * @param amount     the dollar amount to trade (positive)
     * @param quantity   the number of shares to trade, or 0 for an asset-class-level trade
     */
    public RebalanceActionSummary(String assetClass, String ticker, String side,
                                  double amount, double quantity) {
        this.assetClass = assetClass;
        this.ticker = ticker;
        this.side = side;
        this.amount = amount;
        this.quantity = quantity;
    }

    public String getAssetClass() {
        return assetClass;
    }

    /** Returns the ticker, or "" for an asset-class-level trade. */
    public String getTicker() {
        return ticker;
    }

    /** Returns "BUY" or "SELL". */
    public String getSide() {
        return side;
    }

    public double getAmount() {
        return amount;
    }

    public double getQuantity() {
        return quantity;
    }
}
