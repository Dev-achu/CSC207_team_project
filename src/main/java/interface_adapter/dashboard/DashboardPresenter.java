package interface_adapter.dashboard;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import use_case.dashboard.AddTransactionOutputBoundary;
import use_case.dashboard.AddTransactionOutputData;
import use_case.dashboard.HoldingSummary;
import use_case.dashboard.TransactionSummary;

/** Turns the dashboard output data into display strings and updates the DashboardViewModel. */
public class DashboardPresenter implements AddTransactionOutputBoundary {
  private final DashboardViewModel dashboardViewModel;

  /** Creates a new {@code DashboardPresenter}. */
  public DashboardPresenter(DashboardViewModel dashboardViewModel) {
    this.dashboardViewModel = dashboardViewModel;
  }

  @Override
  public void prepareSuccessView(AddTransactionOutputData outputData) {
    DashboardState state = dashboardViewModel.getState();

    String valuationNotice = outputData.getValuationNotice();
    state.setTotalValue(
        valuationNotice.isEmpty() ? formatMoney(outputData.getTotalValue()) : "Unavailable");

    Map<String, String> allocation = new LinkedHashMap<>();
    Map<String, Double> allocationPercentages = new LinkedHashMap<>();
    for (Map.Entry<String, Double> entry : outputData.getAllocation().entrySet()) {
      allocation.put(
          entry.getKey(), String.format(Locale.CANADA, "%.1f%%", entry.getValue() * 100));
      allocationPercentages.put(entry.getKey(), entry.getValue() * 100);
    }
    state.setAllocation(allocation);
    state.setAllocationPercentages(allocationPercentages);

    List<String> rows = new ArrayList<>();
    for (HoldingSummary holding : outputData.getHoldings()) {
      rows.add(
          String.format(
              Locale.CANADA,
              "%s (%s): %s shares @ %s = %s",
              holding.getTicker(),
              holding.getAssetClass(),
              formatQuantity(holding.getQuantity()),
              formatMoney(holding.getPrice()),
              formatMoney(holding.getMarketValue())));
    }
    state.setHoldingRows(rows);

    List<HoldingTableRow> table = new ArrayList<>();
    double totalCost = 0;
    double totalGain = 0;
    for (HoldingSummary holding : outputData.getHoldings()) {
      table.add(
          new HoldingTableRow(
              holding.getTicker(),
              holding.getAssetClass(),
              formatQuantity(holding.getQuantity()),
              formatMoney(holding.getPrice()),
              formatMoney(holding.getMarketValue()),
              formatMoney(holding.getAverageCost()),
              formatGain(holding.getGain(), holding.getGainFraction())));
      totalCost += holding.getCostBasis();
      totalGain += holding.getGain();
    }
    state.setHoldingTable(table);
    state.setTotalGain(
        table.isEmpty() || !valuationNotice.isEmpty()
            ? ""
            : formatGain(totalGain, totalCost == 0 ? 0 : totalGain / totalCost));

    List<TransactionTableRow> history = new ArrayList<>();
    for (TransactionSummary trade : outputData.getTransactions()) {
      history.add(
          new TransactionTableRow(
              trade.getId(),
              trade.getDate().toString(),
              describeType(trade),
              trade.getTicker(),
              formatQuantity(trade.getQuantity()),
              formatMoney(trade.getPrice()),
              formatMoney(trade.getTotal())));
    }
    state.setTransactionTable(history);

    if (!valuationNotice.isEmpty()) {
      state.setWarning(valuationNotice);
    } else if (outputData.getStalePriceTickers().isEmpty()) {
      state.setWarning("");
    } else {
      state.setWarning(
          "Could not fetch current prices for "
              + String.join(", ", outputData.getStalePriceTickers())
              + "; showing last known price.");
    }
    state.setError("");

    dashboardViewModel.setState(state);
    dashboardViewModel.firePropertyChanged();
  }

  @Override
  public void prepareFailView(String errorMessage) {
    DashboardState state = dashboardViewModel.getState();
    state.setError(errorMessage);
    dashboardViewModel.setState(state);
    dashboardViewModel.firePropertyChanged();
  }

  private static String formatMoney(double amount) {
    return String.format(Locale.CANADA, "$%,.2f", amount);
  }

  /**
   * Formats a share count with thousands separators and at most 4 decimals, e.g. "1,250" or "2.5".
   * A tiny non-zero amount shows as "<0.0001" rather than looking like 0.
   */
  static String formatQuantity(double quantity) {
    if (quantity > 0 && quantity < 0.00005) {
      return "<0.0001";
    }
    DecimalFormat format =
        new DecimalFormat("#,##0.####", DecimalFormatSymbols.getInstance(Locale.CANADA));
    return format.format(quantity);
  }

  /** Cash moves are shown as deposits and withdrawals rather than buys and sells. */
  private static String describeType(TransactionSummary trade) {
    if (!"CASH".equals(trade.getTicker())) {
      return trade.getType();
    }
    return "BUY".equals(trade.getType()) ? "DEPOSIT" : "WITHDRAW";
  }

  /** Formats a gain or loss with its sign and percentage, e.g. "+$440.00 (+26.7%)". */
  static String formatGain(double gain, double fraction) {
    // Treat rounding noise as no change, so it never shows as "-$0.00".
    if (Math.abs(gain) < 0.005) {
      gain = 0;
      fraction = 0;
    }
    String sign = gain < 0 ? "-" : "+";
    return String.format(
        Locale.CANADA, "%s$%,.2f (%s%.1f%%)", sign, Math.abs(gain), sign, Math.abs(fraction) * 100);
  }
}
