package entity;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * The weight a user wants each asset class to have in their portfolio.
 * Weights are fractions between 0 and 1 (the same scale as
 * {@link Portfolio#getAllocation(Map)}) and must add up to 1, i.e. 100%.
 * A TargetAllocation is immutable and always valid once constructed.
 */
public class TargetAllocation {
    /** How far the weights may be from adding up to exactly 1 (allows for rounding). */
    public static final double SUM_TOLERANCE = 1e-4;

    private final Map<AssetClass, Double> weights;

    /**
     * Creates a target allocation.
     *
     * @param weights the target fraction (0 to 1) for each asset class; asset
     *                classes that are left out have a target of 0
     * @throws IllegalArgumentException if weights is null or empty, contains a
     *                                  null key or value, contains a negative
     *                                  weight, or does not add up to 1
     */
    public TargetAllocation(Map<AssetClass, Double> weights) {
        if (weights == null || weights.isEmpty()) {
            throw new IllegalArgumentException("At least one target weight is required.");
        }
        Map<AssetClass, Double> copy = new EnumMap<>(AssetClass.class);
        double sum = 0;
        for (Map.Entry<AssetClass, Double> entry : weights.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                throw new IllegalArgumentException("Target weights must not contain null entries.");
            }
            double weight = entry.getValue();
            if (Double.isNaN(weight) || weight < 0) {
                throw new IllegalArgumentException("Target weights must not be negative.");
            }
            copy.put(entry.getKey(), weight);
            sum += weight;
        }
        if (Math.abs(sum - 1.0) > SUM_TOLERANCE) {
            throw new IllegalArgumentException("Target weights must add up to 100%.");
        }
        this.weights = Collections.unmodifiableMap(copy);
    }

    /**
     * Returns the target fraction for an asset class.
     *
     * @param assetClass the asset class to look up
     * @return the target fraction between 0 and 1, or 0 if no target was set
     */
    public double getWeight(AssetClass assetClass) {
        return weights.getOrDefault(assetClass, 0.0);
    }

    /**
     * Returns all target weights that were set, in asset class order.
     *
     * @return an unmodifiable map from asset class to target fraction
     */
    public Map<AssetClass, Double> getWeights() {
        return weights;
    }
}
