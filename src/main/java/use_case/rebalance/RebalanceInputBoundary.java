package use_case.rebalance;

/**
 * Input boundary for UC5 Rebalancing Planner.
 * Implemented by the interactor and called by the controller.
 */
public interface RebalanceInputBoundary {

    /**
     * Computes the user's drift from their target allocation and, if needed,
     * a buy/sell plan. The result (or an error) is reported through the
     * output boundary.
     *
     * @param inputData the user's targets and drift threshold
     */
    void execute(RebalanceInputData inputData);
}
