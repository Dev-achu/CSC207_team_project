package use_case.rebalance;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * The result of planning a rebalance. Created by the interactor and passed to
 * the presenter. All weights and drifts are fractions (0.6 means 60%) keyed by
 * asset class name, in asset class order.
 */
public class RebalanceOutputData {
    private final double totalValue;
    private final double driftThreshold;
    private final Map<String, Double> currentWeights;
    private final Map<String, Double> targetWeights;
    private final Map<String, Double> drift;
    private final List<RebalanceActionSummary> assetClassActions;
    private final List<RebalanceActionSummary> holdingActions;
    private final List<String> stalePriceTickers;

    /**
     * Creates the output data.
     *
     * @param totalValue        the total market value of the portfolio
     * @param driftThreshold    the drift threshold used, as a fraction
     * @param currentWeights    current fraction per asset class
     * @param targetWeights     target fraction per asset class
     * @param drift             current minus target per asset class
     * @param assetClassActions one trade per asset class (empty if no rebalancing is needed)
     * @param holdingActions    the trades broken down per holding
     * @param stalePriceTickers tickers whose current price could not be fetched,
     *                          so their last traded price was used instead
     */
    public RebalanceOutputData(double totalValue, double driftThreshold,
                               Map<String, Double> currentWeights, Map<String, Double> targetWeights,
                               Map<String, Double> drift,
                               List<RebalanceActionSummary> assetClassActions,
                               List<RebalanceActionSummary> holdingActions,
                               List<String> stalePriceTickers) {
        this.totalValue = totalValue;
        this.driftThreshold = driftThreshold;
        this.currentWeights = Collections.unmodifiableMap(currentWeights);
        this.targetWeights = Collections.unmodifiableMap(targetWeights);
        this.drift = Collections.unmodifiableMap(drift);
        this.assetClassActions = Collections.unmodifiableList(assetClassActions);
        this.holdingActions = Collections.unmodifiableList(holdingActions);
        this.stalePriceTickers = Collections.unmodifiableList(stalePriceTickers);
    }

    public double getTotalValue() {
        return totalValue;
    }

    /** Returns the drift threshold as a fraction, e.g. 0.05 for 5%. */
    public double getDriftThreshold() {
        return driftThreshold;
    }

    public Map<String, Double> getCurrentWeights() {
        return currentWeights;
    }

    public Map<String, Double> getTargetWeights() {
        return targetWeights;
    }

    /** Returns current minus target per asset class; positive means overweight. */
    public Map<String, Double> getDrift() {
        return drift;
    }

    public List<RebalanceActionSummary> getAssetClassActions() {
        return assetClassActions;
    }

    public List<RebalanceActionSummary> getHoldingActions() {
        return holdingActions;
    }

    public List<String> getStalePriceTickers() {
        return stalePriceTickers;
    }

    /** Returns whether the plan contains any trades. */
    public boolean isRebalancingNeeded() {
        return !assetClassActions.isEmpty();
    }
}
