package interface_adapter.rebalance;

import use_case.rebalance.RebalanceInputBoundary;
import use_case.rebalance.RebalanceInputData;

import java.util.Map;

/**
 * Receives "plan a rebalance" requests from the View, packages them as input
 * data, and starts the Rebalancing Planner use case.
 */
public class RebalanceController {
    /** The drift threshold used when the user does not choose one, in percentage points. */
    public static final double DEFAULT_DRIFT_THRESHOLD_PERCENT = 5.0;

    private final RebalanceInputBoundary rebalanceInteractor;

    public RebalanceController(RebalanceInputBoundary rebalanceInteractor) {
        this.rebalanceInteractor = rebalanceInteractor;
    }

    /**
     * Plans a rebalance for the logged-in user.
     *
     * @param username              the logged-in user's username
     * @param targetPercentages     target percentage (0 to 100) per asset class name, e.g. "STOCK" to 60.0
     * @param driftThresholdPercent how far, in percentage points, an asset class may drift
     *                              before trades are suggested
     */
    public void execute(String username, Map<String, Double> targetPercentages, double driftThresholdPercent) {
        rebalanceInteractor.execute(new RebalanceInputData(username, targetPercentages, driftThresholdPercent));
    }

    /**
     * Plans a rebalance using the default drift threshold of 5%.
     *
     * @param username          the logged-in user's username
     * @param targetPercentages target percentage (0 to 100) per asset class name
     */
    public void execute(String username, Map<String, Double> targetPercentages) {
        execute(username, targetPercentages, DEFAULT_DRIFT_THRESHOLD_PERCENT);
    }
}
