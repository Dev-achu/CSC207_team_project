package interface_adapter.rebalance;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import use_case.rebalance.RebalanceActionSummary;
import use_case.rebalance.RebalanceOutputBoundary;
import use_case.rebalance.RebalanceOutputData;

/** Turns the rebalancing output data into display strings and updates the RebalanceViewModel. */
public class RebalancePresenter implements RebalanceOutputBoundary {
  /** Allows for rounding when deciding whether a drift is past the threshold. */
  private static final double DRIFT_TOLERANCE = 1e-9;

  private final RebalanceViewModel rebalanceViewModel;

  /** Creates a new {@code RebalancePresenter}. */
  public RebalancePresenter(RebalanceViewModel rebalanceViewModel) {
    this.rebalanceViewModel = rebalanceViewModel;
  }

  @Override
  public void prepareSuccessView(RebalanceOutputData outputData) {
    RebalanceState state = fillCommonFields(outputData);
    state.setMessage(
        String.format(
            Locale.CANADA,
            "Rebalancing needed: at least one asset class is more than %s away from its target.",
            formatPercent(outputData.getDriftThreshold())));
    state.setAssetClassActionRows(formatAssetClassActions(outputData.getAssetClassActions()));
    state.setHoldingActionRows(formatHoldingActions(outputData.getHoldingActions()));
    state.setAssetClassTrades(toTradeRows(outputData.getAssetClassActions()));
    state.setHoldingTrades(toTradeRows(outputData.getHoldingActions()));
    publish(state);
  }

  @Override
  public void prepareNoRebalanceNeededView(RebalanceOutputData outputData) {
    RebalanceState state = fillCommonFields(outputData);
    state.setMessage(
        String.format(
            Locale.CANADA,
            "No rebalancing needed: every asset class is within %s of its target.",
            formatPercent(outputData.getDriftThreshold())));
    state.setAssetClassActionRows(new ArrayList<>());
    state.setHoldingActionRows(new ArrayList<>());
    state.setAssetClassTrades(new ArrayList<>());
    state.setHoldingTrades(new ArrayList<>());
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

    state.setDriftThreshold(formatPercent(outputData.getDriftThreshold()));

    List<String> driftRows = new ArrayList<>();
    List<DriftTableRow> driftTable = new ArrayList<>();
    for (Map.Entry<String, Double> entry : outputData.getDrift().entrySet()) {
      String assetClass = entry.getKey();
      String current = formatPercent(outputData.getCurrentWeights().get(assetClass));
      String target = formatPercent(outputData.getTargetWeights().get(assetClass));
      String drift = formatSignedPercent(entry.getValue());
      driftRows.add(
          String.format(
              Locale.CANADA,
              "%s: current %s, target %s, drift %s",
              assetClass,
              current,
              target,
              drift));
      boolean outside =
          Math.abs(entry.getValue()) > outputData.getDriftThreshold() + DRIFT_TOLERANCE;
      driftTable.add(
          new DriftTableRow(
              assetClass, current, target, drift, driftStatus(entry.getValue(), outside), outside));
    }
    state.setDriftRows(driftRows);
    state.setDriftTable(driftTable);

    if (outputData.getStalePriceTickers().isEmpty()) {
      state.setWarning("");
    } else {
      state.setWarning(
          "Could not fetch current prices for "
              + String.join(", ", outputData.getStalePriceTickers())
              + "; using last known price.");
    }
    state.setError("");
    return state;
  }

  private static List<String> formatAssetClassActions(List<RebalanceActionSummary> actions) {
    List<String> rows = new ArrayList<>();
    for (RebalanceActionSummary action : actions) {
      rows.add(
          String.format(
              Locale.CANADA,
              "%s %s of %s",
              action.getSide(),
              formatMoney(action.getAmount()),
              action.getAssetClass()));
    }
    return rows;
  }

  private static List<String> formatHoldingActions(List<RebalanceActionSummary> actions) {
    List<String> rows = new ArrayList<>();
    for (RebalanceActionSummary action : actions) {
      rows.add(
          String.format(
              Locale.CANADA,
              "%s %s shares of %s (%s)",
              action.getSide(),
              formatQuantity(action.getQuantity()),
              action.getTicker(),
              formatMoney(action.getAmount())));
    }
    return rows;
  }

  /** Describes a drift in words, so the table never relies on colour alone. */
  private static String driftStatus(double drift, boolean outsideThreshold) {
    if (!outsideThreshold) {
      return "Within range";
    }
    return drift > 0 ? "Over target" : "Under target";
  }

  private static List<TradeTableRow> toTradeRows(List<RebalanceActionSummary> actions) {
    List<TradeTableRow> rows = new ArrayList<>();
    for (RebalanceActionSummary action : actions) {
      String shares = action.getTicker().isEmpty() ? "" : formatQuantity(action.getQuantity());
      rows.add(
          new TradeTableRow(
              action.getSide(),
              action.getTicker(),
              action.getAssetClass(),
              shares,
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
    double percent = fraction * 100;
    if (Math.abs(percent) < 0.05) {
      percent = 0.0;
    }
    return String.format(Locale.CANADA, "%+.1f%%", percent);
  }

  /** Shows whole share counts without decimals and fractional ones to 4 places. */
  private static String formatQuantity(double quantity) {
    if (Math.abs(quantity - Math.rint(quantity)) < 1e-9) {
      return String.valueOf((long) Math.rint(quantity));
    }
    return String.format(Locale.CANADA, "%.4f", quantity);
  }
}
