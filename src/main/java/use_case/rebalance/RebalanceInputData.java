package use_case.rebalance;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The input for planning a rebalance: created by the controller and passed to
 * the interactor through the input boundary. Values are kept exactly as the
 * user entered them (percentages, asset class names as text) so that the
 * interactor can validate them and report friendly errors.
 */
public class RebalanceInputData {
    private final String username;
    private final Map<String, Double> targetPercentages;
    private final double driftThresholdPercent;

    /**
     * Creates the input data.
     *
     * @param username              the logged-in user's username
     * @param targetPercentages     target percentage (0 to 100) per asset class name, e.g. "STOCK" to 60.0
     * @param driftThresholdPercent how far (in percentage points) an asset class may drift before
     *                              a rebalance is suggested, e.g. 5.0
     */
    public RebalanceInputData(String username, Map<String, Double> targetPercentages,
                              double driftThresholdPercent) {
        this.username = username;
        this.targetPercentages = targetPercentages == null
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(targetPercentages));
        this.driftThresholdPercent = driftThresholdPercent;
    }

    public String getUsername() {
        return username;
    }

    /** Returns the target percentage per asset class name, as entered by the user. */
    public Map<String, Double> getTargetPercentages() {
        return targetPercentages;
    }

    /** Returns the drift threshold in percentage points. */
    public double getDriftThresholdPercent() {
        return driftThresholdPercent;
    }
}
