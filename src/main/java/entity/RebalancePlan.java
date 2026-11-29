package entity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The result of planning a rebalance: how far each asset class has drifted
 * from its target, and the buy and sell actions that bring the portfolio back
 * on target. A plan with no actions means no rebalancing is needed.
 * Plans are immutable.
 */
public class RebalancePlan {
    private final double totalValue;
    private final double driftThreshold;
    private final Map<AssetClass, Double> currentWeights;
    private final Map<AssetClass, Double> targetWeights;
    private final List<RebalanceAction> assetClassActions;
    private final List<RebalanceAction> holdingActions;

    /**
     * Creates a plan.
     *
     * @param totalValue        the total market value of the portfolio
     * @param driftThreshold    the largest drift (as a fraction, e.g. 0.05) tolerated without rebalancing
     * @param currentWeights    the current fraction of value in each asset class
     * @param targetWeights     the target fraction for each asset class
     * @param assetClassActions one action per asset class that needs to be bought or sold
     * @param holdingActions    the same trades broken down per holding, where possible
     */
    public RebalancePlan(double totalValue, double driftThreshold,
                         Map<AssetClass, Double> currentWeights, Map<AssetClass, Double> targetWeights,
                         List<RebalanceAction> assetClassActions, List<RebalanceAction> holdingActions) {
        this.totalValue = totalValue;
        this.driftThreshold = driftThreshold;
        this.currentWeights = Collections.unmodifiableMap(copyOf(currentWeights));
        this.targetWeights = Collections.unmodifiableMap(copyOf(targetWeights));
        this.assetClassActions = Collections.unmodifiableList(new ArrayList<>(assetClassActions));
        this.holdingActions = Collections.unmodifiableList(new ArrayList<>(holdingActions));
    }

    private static Map<AssetClass, Double> copyOf(Map<AssetClass, Double> weights) {
        Map<AssetClass, Double> copy = new EnumMap<>(AssetClass.class);
        copy.putAll(weights);
        return copy;
    }

    /**
     * Returns the drift of each asset class: current weight minus target weight.
     * A positive drift means the class is overweight; negative means underweight.
     * Every asset class that is either held or has a target is included.
     *
     * @return a map from asset class to drift as a fraction (e.g. 0.1 for +10%)
     */
    public Map<AssetClass, Double> getDriftSummary() {
        Map<AssetClass, Double> drift = new EnumMap<>(AssetClass.class);
        for (AssetClass assetClass : AssetClass.values()) {
            if (currentWeights.containsKey(assetClass) || targetWeights.containsKey(assetClass)) {
                drift.put(assetClass, getCurrentWeight(assetClass) - getTargetWeight(assetClass));
            }
        }
        return drift;
    }

    /**
     * Returns the largest absolute drift across all asset classes.
     *
     * @return the maximum of |current - target|, or 0 if there are no asset classes
     */
    public double getMaxAbsoluteDrift() {
        double max = 0;
        for (double drift : getDriftSummary().values()) {
            max = Math.max(max, Math.abs(drift));
        }
        return max;
    }

    /**
     * Returns whether the portfolio needs to be rebalanced.
     *
     * @return true if the plan contains at least one action
     */
    public boolean isRebalancingNeeded() {
        return !assetClassActions.isEmpty();
    }

    public double getTotalValue() {
        return totalValue;
    }

    public double getDriftThreshold() {
        return driftThreshold;
    }

    /** Returns the current fraction for an asset class, or 0 if it is not held. */
    public double getCurrentWeight(AssetClass assetClass) {
        return currentWeights.getOrDefault(assetClass, 0.0);
    }

    /** Returns the target fraction for an asset class, or 0 if it has no target. */
    public double getTargetWeight(AssetClass assetClass) {
        return targetWeights.getOrDefault(assetClass, 0.0);
    }

    public Map<AssetClass, Double> getCurrentWeights() {
        return currentWeights;
    }

    public Map<AssetClass, Double> getTargetWeights() {
        return targetWeights;
    }

    /** Returns one action per asset class to buy or sell, in asset class order. */
    public List<RebalanceAction> getAssetClassActions() {
        return assetClassActions;
    }

    /** Returns the per-holding breakdown of the asset class actions. */
    public List<RebalanceAction> getHoldingActions() {
        return holdingActions;
    }
}
