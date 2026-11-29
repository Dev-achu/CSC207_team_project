package view;

import interface_adapter.rebalance.RebalanceController;
import interface_adapter.rebalance.RebalanceState;
import interface_adapter.rebalance.RebalanceViewModel;

import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import java.io.PrintStream;
import java.util.Map;

/**
 * Text-based Rebalancing Planner screen (no GUI). It sends the user's targets
 * to the controller and, as an observer of the RebalanceViewModel, prints the
 * resulting plan whenever the presenter updates the state. A Swing view can
 * later replace this class without changing any other UC5 code.
 */
public class RebalanceView implements PropertyChangeListener {
    private final RebalanceViewModel viewModel;
    private final RebalanceController controller;
    private final PrintStream out;

    /**
     * Creates the view and registers it with the ViewModel.
     *
     * @param viewModel  the ViewModel to observe
     * @param controller the controller to send requests to
     * @param out        where the plan is printed, e.g. System.out
     */
    public RebalanceView(RebalanceViewModel viewModel, RebalanceController controller, PrintStream out) {
        this.viewModel = viewModel;
        this.controller = controller;
        this.out = out;
        this.viewModel.addPropertyChangeListener(this);
    }

    /**
     * Asks for a rebalancing plan, as if the user had submitted the form.
     *
     * @param username              the logged-in user's username
     * @param targetPercentages     target percentage per asset class name
     * @param driftThresholdPercent the drift threshold in percentage points
     */
    public void requestPlan(String username, Map<String, Double> targetPercentages, double driftThresholdPercent) {
        controller.execute(username, targetPercentages, driftThresholdPercent);
    }

    @Override
    public void propertyChange(PropertyChangeEvent evt) {
        out.print(render((RebalanceState) evt.getNewValue()));
    }

    /**
     * Formats a state as the text shown to the user.
     *
     * @param state the state to show
     * @return the text, ending with a newline
     */
    public static String render(RebalanceState state) {
        StringBuilder text = new StringBuilder();
        text.append("=== Rebalancing Planner ===").append(System.lineSeparator());
        if (!state.getError().isEmpty()) {
            text.append("Error: ").append(state.getError()).append(System.lineSeparator());
            return text.toString();
        }
        text.append("Total value: ").append(state.getTotalValue()).append(System.lineSeparator());
        if (!state.getWarning().isEmpty()) {
            text.append("Warning: ").append(state.getWarning()).append(System.lineSeparator());
        }
        text.append("Drift:").append(System.lineSeparator());
        appendRows(text, state.getDriftRows());
        text.append(state.getMessage()).append(System.lineSeparator());
        if (state.isRebalancingNeeded()) {
            text.append("Trades by asset class:").append(System.lineSeparator());
            appendRows(text, state.getAssetClassActionRows());
            if (!state.getHoldingActionRows().isEmpty()) {
                text.append("Trades by holding:").append(System.lineSeparator());
                appendRows(text, state.getHoldingActionRows());
            }
        }
        return text.toString();
    }

    private static void appendRows(StringBuilder text, Iterable<String> rows) {
        for (String row : rows) {
            text.append("  ").append(row).append(System.lineSeparator());
        }
    }
}
