package use_case.rebalance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import data_access.InMemoryPortfolioRepository;
import entity.AssetClass;
import entity.Portfolio;
import entity.Security;
import entity.Transaction;
import entity.TransactionType;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import use_case.dashboard.PriceUnavailableException;

class RebalanceInteractorTest {
  private static final double DELTA = 1e-6;
  private static final LocalDate DATE = LocalDate.of(2026, 11, 20);
  private static final String USER = "sean";

  private final Security apple = new Security("AAPL", "Apple Inc.", AssetClass.STOCK);
  private final Security microsoft = new Security("MSFT", "Microsoft Corp.", AssetClass.STOCK);
  private final Security bonds =
      new Security("BND", "Vanguard Total Bond Market ETF", AssetClass.BOND);

  private InMemoryPortfolioRepository repository;
  private StubPrices prices;
  private Portfolio portfolio;

  /** A fake price source so tests never touch a real API. */
  private static class StubPrices implements RebalanceStockDataAccessInterface {
    private final Map<String, Double> prices = new HashMap<>();
    private final Set<String> failingTickers = new HashSet<>();

    @Override
    public double getCurrentPrice(String ticker) throws PriceUnavailableException {
      if (failingTickers.contains(ticker)) {
        throw new PriceUnavailableException("API down");
      }
      return prices.get(ticker);
    }
  }

  /** Remembers which output method the interactor called, and with what. */
  private static class RecordingPresenter implements RebalanceOutputBoundary {
    RebalanceOutputData successData;
    RebalanceOutputData noRebalanceData;
    String failMessage;

    @Override
    public void prepareSuccessView(RebalanceOutputData outputData) {
      successData = outputData;
    }

    @Override
    public void prepareNoRebalanceNeededView(RebalanceOutputData outputData) {
      noRebalanceData = outputData;
    }

    @Override
    public void prepareFailView(String errorMessage) {
      failMessage = errorMessage;
    }
  }

  @BeforeEach
  void setUp() {
    repository = new InMemoryPortfolioRepository();
    prices = new StubPrices();
    prices.prices.put("AAPL", 150.0);
    prices.prices.put("MSFT", 300.0);
    prices.prices.put("BND", 50.0);

    // 10 AAPL @ 150 = 1500 (STOCK 60%), 20 BND @ 50 = 1000 (BOND 40%), total 2500.
    portfolio = new Portfolio("p1", USER, "My Portfolio");
    buy(apple, 10, 100);
    buy(bonds, 20, 50);
    repository.save(portfolio);
  }

  private void buy(Security security, double quantity, double price) {
    portfolio.addTransaction(
        new Transaction("t", security, TransactionType.BUY, quantity, price, DATE));
  }

  private static Map<String, Double> targets(Object... pairs) {
    Map<String, Double> targets = new LinkedHashMap<>();
    for (int i = 0; i < pairs.length; i += 2) {
      targets.put(
          (String) pairs[i], pairs[i + 1] == null ? null : ((Number) pairs[i + 1]).doubleValue());
    }
    return targets;
  }

  private RecordingPresenter run(Map<String, Double> targets, double thresholdPercent) {
    RecordingPresenter presenter = new RecordingPresenter();
    new RebalanceInteractor(repository, prices, presenter)
        .execute(new RebalanceInputData(USER, targets, thresholdPercent));
    return presenter;
  }

  private static RebalanceActionSummary find(List<RebalanceActionSummary> actions, String key) {
    for (RebalanceActionSummary action : actions) {
      if (action.getAssetClass().equals(key) || action.getTicker().equals(key)) {
        return action;
      }
    }
    return null;
  }

  // ----- main flow -----

  @Test
  void driftPastThresholdProducesBuyAndSellPlan() {
    RecordingPresenter presenter = run(targets("STOCK", 50, "BOND", 50), 5);

    assertNull(presenter.failMessage);
    RebalanceOutputData data = presenter.successData;
    assertNotNull(data);
    assertTrue(data.isRebalancingNeeded());
    assertEquals(2500, data.getTotalValue(), DELTA);
    assertEquals(0.10, data.getDrift().get("STOCK"), DELTA);
    assertEquals(-0.10, data.getDrift().get("BOND"), DELTA);

    RebalanceActionSummary stock = find(data.getAssetClassActions(), "STOCK");
    assertEquals("SELL", stock.getSide());
    assertEquals(250, stock.getAmount(), DELTA);
    RebalanceActionSummary bond = find(data.getAssetClassActions(), "BOND");
    assertEquals("BUY", bond.getSide());
    assertEquals(250, bond.getAmount(), DELTA);

    RebalanceActionSummary aapl = find(data.getHoldingActions(), "AAPL");
    assertEquals("SELL", aapl.getSide());
    assertEquals(250.0 / 150, aapl.getQuantity(), DELTA);
    RebalanceActionSummary bnd = find(data.getHoldingActions(), "BND");
    assertEquals("BUY", bnd.getSide());
    assertEquals(5, bnd.getQuantity(), DELTA);
  }

  @Test
  void portfolioOnTargetReportsNoRebalancingNeeded() {
    RecordingPresenter presenter = run(targets("STOCK", 60, "BOND", 40), 5);

    assertNull(presenter.successData);
    assertNotNull(presenter.noRebalanceData);
    assertFalse(presenter.noRebalanceData.isRebalancingNeeded());
    assertTrue(presenter.noRebalanceData.getAssetClassActions().isEmpty());
    assertEquals(0, presenter.noRebalanceData.getDrift().get("STOCK"), DELTA);
  }

  @Test
  void driftWithinThresholdReportsNoRebalancingNeeded() {
    RecordingPresenter presenter = run(targets("STOCK", 57, "BOND", 43), 5);

    assertNotNull(presenter.noRebalanceData);
    assertEquals(0.03, presenter.noRebalanceData.getDrift().get("STOCK"), DELTA);
  }

  @Test
  void driftExactlyAtThresholdDoesNotTriggerRebalance() {
    RecordingPresenter presenter = run(targets("STOCK", 55, "BOND", 45), 5);

    assertNotNull(presenter.noRebalanceData);
  }

  @Test
  void zeroThresholdRebalancesAnyDrift() {
    RecordingPresenter presenter = run(targets("STOCK", 59, "BOND", 41), 0);

    assertNotNull(presenter.successData);
    assertEquals(
        25, find(presenter.successData.getAssetClassActions(), "STOCK").getAmount(), DELTA);
  }

  @Test
  void newAssetClassGetsClassLevelBuyOnly() {
    RecordingPresenter presenter = run(targets("STOCK", 50, "BOND", 40, "CASH", 10), 5);

    RebalanceOutputData data = presenter.successData;
    RebalanceActionSummary cash = find(data.getAssetClassActions(), "CASH");
    assertEquals("BUY", cash.getSide());
    assertEquals(250, cash.getAmount(), DELTA);
    // BOND is already on target, so it is not traded.
    assertNull(find(data.getAssetClassActions(), "BOND"));
    // There is no CASH holding to buy more of, so only AAPL appears per holding.
    assertEquals(1, data.getHoldingActions().size());
    assertEquals("AAPL", data.getHoldingActions().get(0).getTicker());
  }

  @Test
  void classTradeIsSplitAcrossHoldingsByValue() {
    buy(microsoft, 5, 300); // adds 1500 of STOCK: STOCK 3000 (75%), BOND 1000 (25%), total 4000
    repository.save(portfolio);

    RecordingPresenter presenter = run(targets("STOCK", 50, "BOND", 50), 5);

    RebalanceOutputData data = presenter.successData;
    assertEquals(1000, find(data.getAssetClassActions(), "STOCK").getAmount(), DELTA);
    // AAPL and MSFT are each worth 1500, so each sells half of the 1000.
    assertEquals(500, find(data.getHoldingActions(), "AAPL").getAmount(), DELTA);
    assertEquals(500, find(data.getHoldingActions(), "MSFT").getAmount(), DELTA);
  }

  @Test
  void totalBoughtEqualsTotalSold() {
    buy(microsoft, 3, 300);
    repository.save(portfolio);

    RecordingPresenter presenter =
        run(targets("STOCK", 20, "BOND", 30, "COMMODITY", 25, "CASH", 25), 5);

    double bought = 0;
    double sold = 0;
    for (RebalanceActionSummary action : presenter.successData.getAssetClassActions()) {
      if (action.getSide().equals("BUY")) {
        bought += action.getAmount();
      } else {
        sold += action.getAmount();
      }
    }
    assertEquals(sold, bought, DELTA);
  }

  @Test
  void targetOfZeroSellsTheWholeClass() {
    RecordingPresenter presenter = run(targets("BOND", 100), 5);

    RebalanceActionSummary aapl = find(presenter.successData.getHoldingActions(), "AAPL");
    assertEquals("SELL", aapl.getSide());
    assertEquals(10, aapl.getQuantity(), DELTA);
  }

  @Test
  void assetClassNamesAreCaseInsensitive() {
    RecordingPresenter presenter = run(targets(" stock ", 50, "Bond", 50), 5);

    assertNull(presenter.failMessage);
    assertNotNull(presenter.successData);
  }

  @Test
  void priceFetchFailureFallsBackToLastTradePrice() {
    prices.failingTickers.add("AAPL"); // last trade was 100, so AAPL is worth 1000

    RecordingPresenter presenter = run(targets("STOCK", 50, "BOND", 50), 5);

    assertEquals(List.of("AAPL"), presenter.noRebalanceData.getStalePriceTickers());
    assertEquals(2000, presenter.noRebalanceData.getTotalValue(), DELTA);
  }

  @Test
  void portfolioIsNotModified() {
    run(targets("STOCK", 50, "BOND", 50), 5);

    assertEquals(10, repository.findByOwner(USER).getQuantityOwned("AAPL"), DELTA);
    assertEquals(2, repository.findByOwner(USER).getTransactions().size());
  }

  // ----- error cases -----

  @Test
  void targetsNotAddingUpTo100Fail() {
    RecordingPresenter presenter = run(targets("STOCK", 50, "BOND", 40), 5);

    assertEquals("Targets must add up to 100% (they add up to 90.00%).", presenter.failMessage);
    assertNull(presenter.successData);
    assertNull(presenter.noRebalanceData);
  }

  @Test
  void negativeTargetFails() {
    RecordingPresenter presenter = run(targets("STOCK", 110, "BOND", -10), 5);

    assertEquals("Target for BOND cannot be negative.", presenter.failMessage);
  }

  @Test
  void unknownAssetClassFails() {
    RecordingPresenter presenter = run(targets("CRYPTO", 100), 5);

    assertTrue(presenter.failMessage.startsWith("Unknown asset class: CRYPTO"));
  }

  @Test
  void duplicateAssetClassFails() {
    RecordingPresenter presenter = run(targets("STOCK", 50, "stock", 50), 5);

    assertEquals("Target for STOCK was entered more than once.", presenter.failMessage);
  }

  @Test
  void missingTargetValueFails() {
    RecordingPresenter presenter = run(targets("STOCK", null, "BOND", 100), 5);

    assertEquals("Target for STOCK must be a number.", presenter.failMessage);
  }

  @Test
  void emptyTargetsFail() {
    assertEquals("Please enter at least one target.", run(targets(), 5).failMessage);
    RecordingPresenter presenter = new RecordingPresenter();
    new RebalanceInteractor(repository, prices, presenter)
        .execute(new RebalanceInputData(USER, null, 5));
    assertEquals("Please enter at least one target.", presenter.failMessage);
  }

  @Test
  void invalidThresholdFails() {
    String expected = "Drift threshold must be at least 0% and less than 100%.";
    assertEquals(expected, run(targets("STOCK", 60, "BOND", 40), -1).failMessage);
    assertEquals(expected, run(targets("STOCK", 60, "BOND", 40), 100).failMessage);
    assertEquals(expected, run(targets("STOCK", 60, "BOND", 40), Double.NaN).failMessage);
  }

  @Test
  void userWithNoPortfolioFails() {
    RecordingPresenter presenter = new RecordingPresenter();
    new RebalanceInteractor(repository, prices, presenter)
        .execute(new RebalanceInputData("nobody", targets("STOCK", 100), 5));

    assertEquals(
        "Your portfolio is empty. Add holdings before planning a rebalance.",
        presenter.failMessage);
  }

  @Test
  void portfolioWithNoHoldingsFails() {
    Portfolio soldOut = new Portfolio("p2", "empty", "Sold out");
    soldOut.addTransaction(new Transaction("t1", apple, TransactionType.BUY, 1, 100, DATE));
    soldOut.addTransaction(new Transaction("t2", apple, TransactionType.SELL, 1, 120, DATE));
    repository.save(soldOut);

    RecordingPresenter presenter = new RecordingPresenter();
    new RebalanceInteractor(repository, prices, presenter)
        .execute(new RebalanceInputData("empty", targets("STOCK", 100), 5));

    assertEquals(
        "Your portfolio is empty. Add holdings before planning a rebalance.",
        presenter.failMessage);
  }

  @Test
  void cashHoldingIsValuedAtFaceValueAndGetsHoldingLevelTrades() {
    // $500 of cash; the price source knows nothing about CASH and must not be asked.
    buy(Security.cash(), 500, 1);
    repository.save(portfolio);
    prices.failingTickers.add("CASH");

    // Total 3000: STOCK 50%, BOND 33.3%, CASH 16.7%. Target 50/30/20 moves $100 into cash.
    RecordingPresenter presenter = run(targets("STOCK", 50, "BOND", 30, "CASH", 20), 2);

    assertNull(presenter.failMessage);
    RebalanceOutputData data = presenter.successData;
    assertNotNull(data);
    assertEquals(3000, data.getTotalValue(), DELTA);
    assertTrue(data.getStalePriceTickers().isEmpty());
    RebalanceActionSummary cash = find(data.getHoldingActions(), "CASH");
    assertNotNull(cash, "cash should now appear as a holding to trade");
    assertEquals("BUY", cash.getSide());
    assertEquals(100, cash.getAmount(), DELTA);
    assertEquals(100, cash.getQuantity(), DELTA);
  }
}
