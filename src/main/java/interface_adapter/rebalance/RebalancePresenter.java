package interface_adapter.rebalance;

import use_case.rebalance.RebalanceActionSummary;
import use_case.rebalance.RebalanceOutputBoundary;
import use_case.rebalance.RebalanceOutputData;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Turns the rebalancing output data into display strings and updates the
 * RebalanceViewModel.
 */
public class RebalancePresenter implements RebalanceOutputBoundary {
    private final RebalanceViewModel rebalanceViewModel;

    public RebalancePresenter(RebalanceViewModel rebalanceViewModel) {
        this.rebalanceViewModel = rebalanceViewModel;
    }

    @Override
    public void prepareSuccessView(RebalanceOutputData outputData) {
        RebalanceState state = fillCommonFields(outputData);
        state.setMessage(String.format(Locale.CANADA,
                "Rebalancing needed: at least one asset class is more than %s away from its target.",
                formatPercent(outputData.getDriftThreshold())));
        state.setAssetClassActionRows(formatAssetClassActions(outputData.getAssetClassActions()));
        state.setHoldingActionRows(formatHoldingActions(outputData.getHoldingActions()));
        publish(state);
    }

    @Override
    public void prepareNoRebalanceNeededView(RebalanceOutputData outputData) {
        RebalanceState state = fillCommonFields(outputData);
        state.setMessage(String.format(Locale.CANADA,
                "No rebalancing needed: every asset class is within %s of its target.",
                formatPercent(outputData.getDriftThreshold())));
        state.setAssetClassActionRows(new ArrayList<>());
        state.setHoldingActionRows(new ArrayList<>());
        publish(state);
    }

    @Override
    public void prepareFailView(String errorMessage) {
        RebalanceState state = rebalanceViewModel.getState();
        state.setError(errorMessage);
        publish(state);
    }

    /** Fills in the fields shown for both outcomes: value, drift table, warning and error. */
    private RebalanceState fillCommonFields(RebalanceOutputData outputData) {
        RebalanceState state = rebalanceViewModel.getState();
        state.setTotalValue(formatMoney(outputData.getTotalValue()));
        state.setRebalancingNeeded(outputData.isRebalancingNeeded());

        List<String> driftRows = new ArrayList<>();
        for (Map.Entry<String, Double> entry : outputData.getDrift().entrySet()) {
            String assetClass = entry.getKey();
            driftRows.add(String.format(Locale.CANADA, "%s: current %s, target %s, drift %s",
                    assetClass,
                    formatPercent(outputData.getCurrentWeights().get(assetClass)),
                    formatPercent(outputData.getTargetWeights().get(assetClass)),
                    formatSignedPercent(entry.getValue())));
        }
        state.setDriftRows(driftRows);

        if (outputData.getStalePriceTickers().isEmpty()) {
            state.setWarning("");
        } else {
            state.setWarning("Could not fetch current prices for "
                    + String.join(", ", outputData.getStalePriceTickers())
                    + "; using last known price.");
        }
        state.setError("");
        return state;
    }

    private static List<String> formatAssetClassActions(List<RebalanceActionSummary> actions) {
        List<String> rows = new ArrayList<>();
        for (RebalanceActionSummary action : actions) {
            rows.add(String.format(Locale.CANADA, "%s %s of %s",
                    action.getSide(), formatMoney(action.getAmount()), action.getAssetClass()));
        }
        return rows;
    }

    private static List<String> formatHoldingActions(List<RebalanceActionSummary> actions) {
        List<String> rows = new ArrayList<>();
        for (RebalanceActionSummary action : actions) {
            rows.add(String.format(Locale.CANADA, "%s %s shares of %s (%s)",
                    action.getSide(), formatQuantity(action.getQuantity()), action.getTicker(),
                    formatMoney(action.getAmount())));
        }
        return rows;
    }

    private void publish(RebalanceState state) {
        rebalanceViewModel.setState(state);
        rebalanceViewModel.firePropertyChanged();
    }

    private static String formatMoney(double amount) {
        return String.format(Locale.CANADA, "$%,.2f", amount);
    }

    private static String formatPercent(double fraction) {
        return String.format(Locale.CANADA, "%.1f%%", fraction * 100);
    }

    private static String formatSignedPercent(double fraction) {
        return String.format(Locale.CANADA, "%+.1f%%", fraction * 100);
    }

    /** Shows whole share counts without decimals and fractional ones to 4 places. */
    private static String formatQuantity(double quantity) {
        if (Math.abs(quantity - Math.rint(quantity)) < 1e-9) {
            return String.valueOf((long) Math.rint(quantity));
        }
        return String.format(Locale.CANADA, "%.4f", quantity);
    }
}
