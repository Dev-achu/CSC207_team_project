package interface_adapter.dashboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import entity.TransactionType;
import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import use_case.dashboard.AddTransactionInputBoundary;
import use_case.dashboard.AddTransactionInputData;
import use_case.dashboard.AddTransactionOutputData;
import use_case.dashboard.HoldingSummary;
import use_case.dashboard.TransactionSummary;

class DashboardPresenterTest {

  @Test
  void successViewFormatsValuesAndNotifiesListeners() {
    DashboardViewModel viewModel = new DashboardViewModel();
    int[] notifications = {0};
    viewModel.addPropertyChangeListener(evt -> notifications[0]++);
    DashboardPresenter presenter = new DashboardPresenter(viewModel);

    Map<String, Double> allocation = new LinkedHashMap<>();
    allocation.put("STOCK", 0.6);
    allocation.put("BOND", 0.4);
    List<HoldingSummary> holdings = List.of(new HoldingSummary("AAPL", "STOCK", 10, 150, 1500));
    presenter.prepareSuccessView(
        new AddTransactionOutputData(2500, allocation, holdings, List.of("AAPL")));

    DashboardState state = viewModel.getState();
    assertEquals("$2,500.00", state.getTotalValue());
    assertEquals("60.0%", state.getAllocation().get("STOCK"));
    assertEquals("40.0%", state.getAllocation().get("BOND"));
    assertEquals("AAPL (STOCK): 10 shares @ $150.00 = $1,500.00", state.getHoldingRows().get(0));
    assertTrue(state.getWarning().contains("AAPL"));
    assertEquals("", state.getError());
    assertEquals(1, notifications[0]);
  }

  @Test
  void failViewSetsErrorAndKeepsOldDashboard() {
    DashboardViewModel viewModel = new DashboardViewModel();
    DashboardPresenter presenter = new DashboardPresenter(viewModel);
    presenter.prepareSuccessView(
        new AddTransactionOutputData(
            100, Collections.emptyMap(), Collections.emptyList(), Collections.emptyList()));

    presenter.prepareFailView("Unknown ticker: ZZZZ");

    assertEquals("Unknown ticker: ZZZZ", viewModel.getState().getError());
    assertEquals("$100.00", viewModel.getState().getTotalValue());
  }

  @Test
  void controllerConvertsTypeAndPassesInputData() {
    AddTransactionInputData[] received = new AddTransactionInputData[1];
    AddTransactionInputBoundary fakeInteractor = inputData -> received[0] = inputData;
    AddTransactionController controller = new AddTransactionController(fakeInteractor);

    controller.execute("ryan", "AAPL", "sell", 2, 150, LocalDate.of(2026, 11, 20));

    assertEquals(TransactionType.SELL, received[0].getType());
    assertEquals("AAPL", received[0].getTicker());
    assertEquals(2, received[0].getQuantity());
  }

  @Test
  void holdingRowsShowAverageCostAndGainOrLoss() {
    DashboardViewModel viewModel = new DashboardViewModel();
    DashboardPresenter presenter = new DashboardPresenter(viewModel);
    List<HoldingSummary> holdings =
        List.of(
            new HoldingSummary("AAPL", "STOCK", 10, 190, 1900, 150),
            new HoldingSummary("BND", "BOND", 20, 70, 1400, 75));
    List<TransactionSummary> trades =
        List.of(new TransactionSummary("t1", LocalDate.of(2026, 3, 1), "BUY", "AAPL", 10, 150));

    presenter.prepareSuccessView(
        new AddTransactionOutputData(3300, Map.of(), holdings, List.of(), "", trades));

    DashboardState state = viewModel.getState();
    HoldingTableRow apple = state.getHoldingTable().get(0);
    assertEquals("$150.00", apple.getAverageCost());
    assertEquals("+$400.00 (+26.7%)", apple.getGainLoss());
    assertEquals("-$100.00 (-6.7%)", state.getHoldingTable().get(1).getGainLoss());
    // Cost 1500 + 1500 = 3000, value 3300.
    assertEquals("+$300.00 (+10.0%)", state.getTotalGain());

    TransactionTableRow trade = state.getTransactionTable().get(0);
    assertEquals("t1", trade.getId());
    assertEquals("2026-03-01", trade.getDate());
    assertEquals("$1,500.00", trade.getTotal());
  }

  @Test
  void sharesUseThousandsSeparatorsAndAtMostFourDecimals() {
    assertEquals("1,000,000,010", DashboardPresenter.formatQuantity(1_000_000_010));
    assertEquals("3", DashboardPresenter.formatQuantity(3.0000001000000003));
    assertEquals("2.5", DashboardPresenter.formatQuantity(2.5));
    assertEquals("<0.0001", DashboardPresenter.formatQuantity(0.0000001));
  }

  @Test
  void aBreakEvenHoldingShowsNoGain() {
    assertEquals("+$0.00 (+0.0%)", DashboardPresenter.formatGain(-0.001, -0.00001));
  }

  @Test
  void cashMovesShowAsDepositsAndWithdrawals() {
    DashboardViewModel viewModel = new DashboardViewModel();
    DashboardPresenter presenter = new DashboardPresenter(viewModel);
    List<TransactionSummary> trades =
        List.of(
            new TransactionSummary("w", LocalDate.of(2026, 3, 2), "SELL", "CASH", 200, 1),
            new TransactionSummary("d", LocalDate.of(2026, 3, 1), "BUY", "CASH", 500, 1));

    presenter.prepareSuccessView(
        new AddTransactionOutputData(300, Map.of(), List.of(), List.of(), "", trades));

    assertEquals("WITHDRAW", viewModel.getState().getTransactionTable().get(0).getType());
    assertEquals("DEPOSIT", viewModel.getState().getTransactionTable().get(1).getType());
  }
}
