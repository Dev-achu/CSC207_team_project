package entity;

/**
 * One buy or sell step of a rebalancing plan. An action is either for a whole
 * asset class ("buy $500 of BOND") or for one holding ("sell 3.2 shares of
 * AAPL"). Holding-level actions have a security and a share quantity;
 * asset-class-level actions do not. Actions are immutable.
 */
public class RebalanceAction {
    private final AssetClass assetClass;
    private final Security security;
    private final TransactionType side;
    private final double amount;
    private final double quantity;

    /**
     * Creates an action for a whole asset class.
     *
     * @param assetClass the asset class to buy or sell
     * @param side       BUY or SELL
     * @param amount     the dollar amount to trade; must be greater than 0
     * @return the new action
     * @throws IllegalArgumentException if assetClass or side is null, or amount is not positive
     */
    public static RebalanceAction forAssetClass(AssetClass assetClass, TransactionType side, double amount) {
        return new RebalanceAction(assetClass, null, side, amount, 0);
    }

    /**
     * Creates an action for one holding.
     *
     * @param security the security to buy or sell
     * @param side     BUY or SELL
     * @param amount   the dollar amount to trade; must be greater than 0
     * @param price    the current price per share, used to work out the share
     *                 quantity; must be greater than 0
     * @return the new action
     * @throws IllegalArgumentException if security or side is null, or amount or price is not positive
     */
    public static RebalanceAction forHolding(Security security, TransactionType side, double amount, double price) {
        if (security == null) {
            throw new IllegalArgumentException("Security is required for a holding action.");
        }
        if (price <= 0) {
            throw new IllegalArgumentException("Price must be greater than 0.");
        }
        return new RebalanceAction(security.getAssetClass(), security, side, amount, amount / price);
    }

    private RebalanceAction(AssetClass assetClass, Security security, TransactionType side,
                            double amount, double quantity) {
        if (assetClass == null || side == null) {
            throw new IllegalArgumentException("Asset class and side are required.");
        }
        if (amount <= 0) {
            throw new IllegalArgumentException("Amount must be greater than 0.");
        }
        this.assetClass = assetClass;
        this.security = security;
        this.side = side;
        this.amount = amount;
        this.quantity = quantity;
    }

    /**
     * Returns whether this action is for a single holding rather than a whole asset class.
     *
     * @return true if this action has a security
     */
    public boolean isForHolding() {
        return security != null;
    }

    public AssetClass getAssetClass() {
        return assetClass;
    }

    /**
     * Returns the security to trade.
     *
     * @return the security, or null for an asset-class-level action
     */
    public Security getSecurity() {
        return security;
    }

    public TransactionType getSide() {
        return side;
    }

    /** Returns the dollar amount to trade (always positive). */
    public double getAmount() {
        return amount;
    }

    /** Returns the number of shares to trade, or 0 for an asset-class-level action. */
    public double getQuantity() {
        return quantity;
    }
}
