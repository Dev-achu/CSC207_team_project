package interface_adapter.rebalance;

import org.junit.jupiter.api.Test;
import use_case.rebalance.RebalanceActionSummary;
import use_case.rebalance.RebalanceInputBoundary;
import use_case.rebalance.RebalanceInputData;
import use_case.rebalance.RebalanceOutputData;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for the UC5 presenter and controller.
 */
class RebalancePresenterTest {

    private static RebalanceOutputData planData(List<RebalanceActionSummary> classActions,
                                                List<RebalanceActionSummary> holdingActions,
                                                List<String> stale) {
        Map<String, Double> current = new LinkedHashMap<>();
        current.put("STOCK", 0.6);
        current.put("BOND", 0.4);
        Map<String, Double> target = new LinkedHashMap<>();
        target.put("STOCK", 0.5);
        target.put("BOND", 0.5);
        Map<String, Double> drift = new LinkedHashMap<>();
        drift.put("STOCK", 0.1);
        drift.put("BOND", -0.1);
        return new RebalanceOutputData(2500, 0.05, current, target, drift, classActions, holdingActions, stale);
    }

    @Test
    void successViewFormatsPlanAndNotifiesListeners() {
        RebalanceViewModel viewModel = new RebalanceViewModel();
        int[] notifications = {0};
        viewModel.addPropertyChangeListener(evt -> notifications[0]++);
        RebalancePresenter presenter = new RebalancePresenter(viewModel);

        presenter.prepareSuccessView(planData(
                List.of(new RebalanceActionSummary("STOCK", "", "SELL", 250, 0),
                        new RebalanceActionSummary("BOND", "", "BUY", 250, 0)),
                List.of(new RebalanceActionSummary("STOCK", "AAPL", "SELL", 250, 250.0 / 150),
                        new RebalanceActionSummary("BOND", "BND", "BUY", 250, 5)),
                List.of()));

        RebalanceState state = viewModel.getState();
        assertEquals("$2,500.00", state.getTotalValue());
        assertEquals("STOCK: current 60.0%, target 50.0%, drift +10.0%", state.getDriftRows().get(0));
        assertEquals("BOND: current 40.0%, target 50.0%, drift -10.0%", state.getDriftRows().get(1));
        assertEquals("SELL $250.00 of STOCK", state.getAssetClassActionRows().get(0));
        assertEquals("BUY $250.00 of BOND", state.getAssetClassActionRows().get(1));
        assertEquals("SELL 1.6667 shares of AAPL ($250.00)", state.getHoldingActionRows().get(0));
        assertEquals("BUY 5 shares of BND ($250.00)", state.getHoldingActionRows().get(1));
        assertTrue(state.isRebalancingNeeded());
        assertTrue(state.getMessage().startsWith("Rebalancing needed"));
        assertEquals("", state.getWarning());
        assertEquals("", state.getError());
        assertEquals(1, notifications[0]);
    }

    @Test
    void noRebalanceViewClearsOldTradesAndSaysSoClearly() {
        RebalanceViewModel viewModel = new RebalanceViewModel();
        RebalancePresenter presenter = new RebalancePresenter(viewModel);
        presenter.prepareSuccessView(planData(
                List.of(new RebalanceActionSummary("STOCK", "", "SELL", 250, 0)), List.of(), List.of()));

        presenter.prepareNoRebalanceNeededView(planData(List.of(), List.of(), List.of("AAPL")));

        RebalanceState state = viewModel.getState();
        assertFalse(state.isRebalancingNeeded());
        assertTrue(state.getAssetClassActionRows().isEmpty());
        assertEquals("No rebalancing needed: every asset class is within 5.0% of its target.",
                state.getMessage());
        assertTrue(state.getWarning().contains("AAPL"));
    }

    @Test
    void failViewSetsErrorAndSuccessClearsIt() {
        RebalanceViewModel viewModel = new RebalanceViewModel();
        RebalancePresenter presenter = new RebalancePresenter(viewModel);

        presenter.prepareFailView("Targets must add up to 100%.");
        assertEquals("Targets must add up to 100%.", viewModel.getState().getError());

        presenter.prepareNoRebalanceNeededView(planData(List.of(), List.of(), List.of()));
        assertEquals("", viewModel.getState().getError());
    }

    @Test
    void controllerPassesInputDataWithDefaultThreshold() {
        RebalanceInputData[] received = new RebalanceInputData[1];
        RebalanceInputBoundary fakeInteractor = inputData -> received[0] = inputData;
        RebalanceController controller = new RebalanceController(fakeInteractor);

        controller.execute("sean", Map.of("STOCK", 100.0));
        assertEquals("sean", received[0].getUsername());
        assertEquals(100.0, received[0].getTargetPercentages().get("STOCK"));
        assertEquals(RebalanceController.DEFAULT_DRIFT_THRESHOLD_PERCENT, received[0].getDriftThresholdPercent());

        controller.execute("sean", Map.of("STOCK", 100.0), 2.5);
        assertEquals(2.5, received[0].getDriftThresholdPercent());
    }

    @Test
    void successViewFillsTableRowsForTheGui() {
        RebalanceViewModel viewModel = new RebalanceViewModel();
        RebalancePresenter presenter = new RebalancePresenter(viewModel);

        presenter.prepareSuccessView(planData(
                List.of(new RebalanceActionSummary("STOCK", "", "SELL", 250, 0)),
                List.of(new RebalanceActionSummary("STOCK", "AAPL", "SELL", 250, 2.5)),
                List.of()));

        RebalanceState state = viewModel.getState();
        assertEquals("5.0%", state.getDriftThreshold());
        DriftTableRow stock = state.getDriftTable().get(0);
        assertEquals("STOCK", stock.getAssetClass());
        assertEquals("60.0%", stock.getCurrent());
        assertEquals("50.0%", stock.getTarget());
        assertEquals("+10.0%", stock.getDrift());
        assertEquals("Over target", stock.getStatus());
        assertTrue(stock.isOutsideThreshold());
        assertEquals("Under target", state.getDriftTable().get(1).getStatus());

        TradeTableRow classTrade = state.getAssetClassTrades().get(0);
        assertEquals("SELL", classTrade.getSide());
        assertEquals("", classTrade.getTicker());
        assertEquals("", classTrade.getShares());
        assertEquals("$250.00", classTrade.getAmount());
        TradeTableRow holdingTrade = state.getHoldingTrades().get(0);
        assertEquals("AAPL", holdingTrade.getTicker());
        assertEquals("2.5000", holdingTrade.getShares());
    }

    @Test
    void driftWithinThresholdIsMarkedWithinRange() {
        RebalanceViewModel viewModel = new RebalanceViewModel();
        RebalancePresenter presenter = new RebalancePresenter(viewModel);
        Map<String, Double> weights = Map.of("STOCK", 0.5);
        Map<String, Double> drift = Map.of("STOCK", 0.05);

        presenter.prepareNoRebalanceNeededView(new RebalanceOutputData(1000, 0.05, weights, weights, drift,
                List.of(), List.of(), List.of()));

        DriftTableRow row = viewModel.getState().getDriftTable().get(0);
        assertEquals("Within range", row.getStatus());
        assertFalse(row.isOutsideThreshold());
        assertTrue(viewModel.getState().getHoldingTrades().isEmpty());
    }
}
