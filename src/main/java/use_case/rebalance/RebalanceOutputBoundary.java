package use_case.rebalance;

/**
 * Output boundary for UC5 Rebalancing Planner.
 * Implemented by the presenter and called by the interactor.
 */
public interface RebalanceOutputBoundary {

    /**
     * Called when the portfolio has drifted past the threshold and a buy/sell
     * plan was produced.
     *
     * @param outputData the drift summary and the plan
     */
    void prepareSuccessView(RebalanceOutputData outputData);

    /**
     * Called when every asset class is within the drift threshold, so no
     * trades are needed. The output data still carries the drift summary so
     * the user can see how close they are.
     *
     * @param outputData the drift summary (with no actions)
     */
    void prepareNoRebalanceNeededView(RebalanceOutputData outputData);

    /**
     * Called when a plan could not be made, e.g. invalid targets or an empty portfolio.
     *
     * @param errorMessage a message explaining what went wrong
     */
    void prepareFailView(String errorMessage);
}
