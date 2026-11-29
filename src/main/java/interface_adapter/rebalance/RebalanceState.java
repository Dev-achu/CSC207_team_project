package interface_adapter.rebalance;

import java.util.ArrayList;
import java.util.List;

/**
 * Everything the rebalancing view displays, already formatted as strings.
 */
public class RebalanceState {
    private String totalValue = "$0.00";
    private List<String> driftRows = new ArrayList<>();
    private List<String> assetClassActionRows = new ArrayList<>();
    private List<String> holdingActionRows = new ArrayList<>();
    private boolean rebalancingNeeded;
    private String message = "";
    private String warning = "";
    private String error = "";

    /** Returns the total portfolio value, e.g. "$1,234.50". */
    public String getTotalValue() {
        return totalValue;
    }

    public void setTotalValue(String totalValue) {
        this.totalValue = totalValue;
    }

    /** Returns one line per asset class, e.g. "STOCK: current 70.0%, target 60.0%, drift +10.0%". */
    public List<String> getDriftRows() {
        return driftRows;
    }

    public void setDriftRows(List<String> driftRows) {
        this.driftRows = driftRows;
    }

    /** Returns one line per asset class trade, e.g. "SELL $1,000.00 of STOCK". */
    public List<String> getAssetClassActionRows() {
        return assetClassActionRows;
    }

    public void setAssetClassActionRows(List<String> assetClassActionRows) {
        this.assetClassActionRows = assetClassActionRows;
    }

    /** Returns one line per holding trade, e.g. "SELL 6.6667 shares of AAPL ($1,000.00)". */
    public List<String> getHoldingActionRows() {
        return holdingActionRows;
    }

    public void setHoldingActionRows(List<String> holdingActionRows) {
        this.holdingActionRows = holdingActionRows;
    }

    /** Returns whether the last plan contained trades. */
    public boolean isRebalancingNeeded() {
        return rebalancingNeeded;
    }

    public void setRebalancingNeeded(boolean rebalancingNeeded) {
        this.rebalancingNeeded = rebalancingNeeded;
    }

    /** Returns the headline result, e.g. "No rebalancing needed: ...", or "" before the first plan. */
    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    /** Returns a warning to show the user (e.g. stale prices), or "" if none. */
    public String getWarning() {
        return warning;
    }

    public void setWarning(String warning) {
        this.warning = warning;
    }

    /** Returns an error message for the last request, or "" if it succeeded. */
    public String getError() {
        return error;
    }

    public void setError(String error) {
        this.error = error;
    }
}
