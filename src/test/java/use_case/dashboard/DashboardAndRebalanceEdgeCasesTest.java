package use_case.dashboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import data_access.InMemoryPortfolioRepository;
import entity.AssetClass;
import entity.Portfolio;
import entity.PricePoint;
import entity.Security;
import entity.StockMetrics;
import entity.StockSnapshot;
import entity.TargetAllocation;
import entity.Transaction;
import entity.TransactionType;
import interface_adapter.dashboard.AddTransactionController;
import interface_adapter.dashboard.DashboardPresenter;
import interface_adapter.dashboard.DashboardViewModel;
import interface_adapter.rebalance.RebalancePresenter;
import interface_adapter.rebalance.RebalanceViewModel;
import interface_adapter.stock_lookup.StockLookupController;
import interface_adapter.stock_lookup.StockLookupPresenter;
import interface_adapter.stock_lookup.StockLookupViewModel;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import use_case.MarketPriceSource;
import use_case.PortfolioQuoteCurrency;
import use_case.rebalance.RebalanceInputData;
import use_case.rebalance.RebalanceInteractor;
import use_case.rebalance.RebalancePlanner;
import use_case.rebalance.RebalanceStockDataAccessInterface;
import use_case.stock_lookup.StockDataException;
import use_case.stock_lookup.StockLookupDataAccessInterface;
import use_case.stock_lookup.StockLookupInteractor;

/** Edge-case tests for UC2 (Dashboard), UC3 (Stock Lookup), and UC5 (Rebalance). */
class DashboardAndRebalanceEdgeCasesTest {
  private static final LocalDate TRADE_DATE = LocalDate.of(2026, 2, 10);

  @Test
  void addTransactionSupportsPartialSellSellAllAndFractionalSellAll() {
    InMemoryPortfolioRepository repo = new InMemoryPortfolioRepository();
    Security apple = new Security("AAPL", "Apple Inc.", AssetClass.STOCK);
    DashboardStockDataAccessInterface market =
        new DashboardStockDataAccessInterface() {
          @Override
          public Security findSecurity(String ticker) {
            return "AAPL".equals(ticker) ? apple : null;
          }

          @Override
          public double getCurrentPrice(String ticker) {
            return 200.0;
          }

          @Override
          public MarketPriceSource.Price getMarketPrice(String ticker) {
            return new MarketPriceSource.Price(200.0, true);
          }
        };
    DashboardViewModel vm = new DashboardViewModel();
    AddTransactionController controller =
        new AddTransactionController(
            new AddTransactionInteractor(repo, market, new DashboardPresenter(vm)));

    controller.execute(" alice ", "AAPL", " buy ", 0.3, 180.0, TRADE_DATE);
    assertEquals("", vm.getState().getError());
    assertEquals("$60.00", vm.getState().getTotalValue());
    assertTrue(vm.getState().getWarning().contains("AAPL"));

    // Fractional partial sell + sell-all (0.3 - 0.1 - 0.2) must succeed cleanly.
    controller.execute("alice", "AAPL", "SELL", 0.1, 190.0, TRADE_DATE.plusDays(1));
    assertEquals("", vm.getState().getError());
    assertEquals("$40.00", vm.getState().getTotalValue());

    controller.execute("alice", "AAPL", "SELL", 0.2, 200.0, TRADE_DATE.plusDays(2));
    assertEquals("", vm.getState().getError());
    assertEquals("$0.00", vm.getState().getTotalValue());
    assertTrue(vm.getState().getHoldingTable().isEmpty());
  }

  @Test
  void addTransactionRejectsMixedMarketsBlankUserNullTypeAndNonFiniteValues() {
    InMemoryPortfolioRepository repo = new InMemoryPortfolioRepository();
    Security apple = new Security("AAPL", "Apple Inc.", AssetClass.STOCK);
    Security xiu = new Security("XIU.TO", "iShares TSX 60", AssetClass.STOCK);
    DashboardStockDataAccessInterface market =
        new DashboardStockDataAccessInterface() {
          @Override
          public Security findSecurity(String ticker) {
            if ("AAPL".equals(ticker)) {
              return apple;
            }
            if ("XIU.TO".equals(ticker)) {
              return xiu;
            }
            return null;
          }

          @Override
          public double getCurrentPrice(String ticker) {
            return 100.0;
          }
        };
    DashboardViewModel vm = new DashboardViewModel();
    AddTransactionInteractor interactor =
        new AddTransactionInteractor(repo, market, new DashboardPresenter(vm));

    interactor.execute(
        new AddTransactionInputData("alice", "AAPL", null, 5, 100, TRADE_DATE));
    assertEquals("Select a transaction type.", vm.getState().getError());

    interactor.execute(
        new AddTransactionInputData("   ", "AAPL", TransactionType.BUY, 5, 100, TRADE_DATE));
    assertEquals("Please log in to add transactions.", vm.getState().getError());

    interactor.execute(
        new AddTransactionInputData(
            "alice", "AAPL", TransactionType.BUY, Double.NaN, 100, TRADE_DATE));
    assertEquals("Quantity must be greater than 0.", vm.getState().getError());

    interactor.execute(
        new AddTransactionInputData(
            "alice", "AAPL", TransactionType.BUY, 1, Double.POSITIVE_INFINITY, TRADE_DATE));
    assertEquals("Price must be greater than 0.", vm.getState().getError());

    // Buy AAPL, then attempt to buy Canadian XIU.TO in the same portfolio.
    interactor.execute(
        new AddTransactionInputData("alice", "AAPL", TransactionType.BUY, 5, 100, TRADE_DATE));
    assertEquals("", vm.getState().getError());

    interactor.execute(
        new AddTransactionInputData("alice", "XIU.TO", TransactionType.BUY, 5, 38, TRADE_DATE));
    assertEquals(PortfolioQuoteCurrency.MIXED_MARKETS, vm.getState().getError());
    assertEquals(1, repo.findByOwner("alice").getHoldings().size());
  }

  @Test
  void loadDashboardHandlesEmptyHoldingsAndMixedMarkets() {
    InMemoryPortfolioRepository repo = new InMemoryPortfolioRepository();
    Security apple = new Security("AAPL", "Apple Inc.", AssetClass.STOCK);
    Security xiu = new Security("XIU.TO", "iShares TSX 60", AssetClass.STOCK);

    // Existing portfolio whose position was completely sold out.
    Portfolio emptyHoldings = new Portfolio("p1", "alice", "My Portfolio");
    emptyHoldings.addTransaction(
        new Transaction("1", apple, TransactionType.BUY, 2, 100, TRADE_DATE));
    emptyHoldings.addTransaction(
        new Transaction("2", apple, TransactionType.SELL, 2, 110, TRADE_DATE));
    repo.save(emptyHoldings);

    // Pre-existing mixed-market portfolio loaded directly from storage.
    Portfolio mixed = new Portfolio("p2", "bob", "Mixed");
    mixed.addTransaction(new Transaction("1", apple, TransactionType.BUY, 2, 100, TRADE_DATE));
    mixed.addTransaction(new Transaction("2", xiu, TransactionType.BUY, 2, 38, TRADE_DATE));
    repo.save(mixed);

    DashboardStockDataAccessInterface market =
        new DashboardStockDataAccessInterface() {
          @Override
          public Security findSecurity(String ticker) {
            return apple;
          }

          @Override
          public double getCurrentPrice(String ticker) {
            return 100.0;
          }
        };
    DashboardViewModel vm = new DashboardViewModel();
    LoadDashboardInteractor loader =
        new LoadDashboardInteractor(repo, market, new DashboardPresenter(vm));

    loader.execute(new LoadDashboardInputData(" alice "));
    assertEquals("$0.00", vm.getState().getTotalValue());
    assertTrue(vm.getState().getHoldingTable().isEmpty());
    assertEquals("", vm.getState().getError());

    loader.execute(new LoadDashboardInputData("bob"));
    assertEquals("Unavailable", vm.getState().getTotalValue());
    assertEquals(PortfolioQuoteCurrency.MIXED_MARKETS, vm.getState().getWarning());
  }

  @Test
  void stockLookupControllerPresenterAndInteractorCoverDemoSourceAndFailurePaths() {
    Security apple = new Security("AAPL", "Apple Inc.", AssetClass.STOCK);
    PricePoint quote = new PricePoint(apple, TRADE_DATE, 190.0);
    StockSnapshot snapshot =
        new StockSnapshot(quote, List.of(quote), new StockMetrics(null, null, null));

    StockLookupViewModel vm = new StockLookupViewModel();
    StockLookupPresenter presenter = new StockLookupPresenter(vm);
    StockLookupDataAccessInterface stub =
        ticker -> {
          if ("BAD".equals(ticker)) {
            throw new StockDataException("Ticker not found: BAD.");
          }
          if ("DEMO".equals(ticker)) {
            return new StockLookupDataAccessInterface.Result(
                snapshot, "", "Fundamentals are unavailable.", true);
          }
          return new StockLookupDataAccessInterface.Result(
              snapshot, "", "", false, "Source: Imported (saved closing prices).");
        };
    StockLookupController controller =
        new StockLookupController(new StockLookupInteractor(stub, presenter));

    controller.execute("demo");
    assertTrue(vm.getState().hasResult());
    assertTrue(vm.getState().getStatus().contains("simulated demo prices"));

    controller.execute("aapl");
    assertTrue(vm.getState().hasResult());
    assertTrue(vm.getState().getStatus().contains("Source: Imported"));

    controller.execute("bad");
    assertFalse(vm.getState().hasResult());
    assertEquals("Ticker not found: BAD.", vm.getState().getStatus());
  }

  @Test
  void rebalanceRejectsMixedMarketsNonFiniteInputsAndAvoidsNegativeZeroDrift() {
    InMemoryPortfolioRepository repo = new InMemoryPortfolioRepository();
    Security apple = new Security("AAPL", "Apple Inc.", AssetClass.STOCK);
    Security xiu = new Security("XIU.TO", "TSX", AssetClass.STOCK);
    Portfolio mixed = new Portfolio("p1", "mixed", "Mixed");
    mixed.addTransaction(new Transaction("1", apple, TransactionType.BUY, 5, 100, TRADE_DATE));
    mixed.addTransaction(new Transaction("2", xiu, TransactionType.BUY, 5, 38, TRADE_DATE));
    repo.save(mixed);

    Portfolio us = new Portfolio("p2", "alice", "US");
    us.addTransaction(new Transaction("1", apple, TransactionType.BUY, 10, 100, TRADE_DATE));
    repo.save(us);

    RebalanceStockDataAccessInterface savedMarket =
        new RebalanceStockDataAccessInterface() {
          @Override
          public double getCurrentPrice(String ticker) {
            return 100.0;
          }

          @Override
          public MarketPriceSource.Price getMarketPrice(String ticker) {
            return new MarketPriceSource.Price(100.0, true);
          }
        };

    RebalanceViewModel vm = new RebalanceViewModel();
    RebalanceInteractor interactor =
        new RebalanceInteractor(repo, savedMarket, new RebalancePresenter(vm));

    interactor.execute(new RebalanceInputData("mixed", Map.of("STOCK", 100.0), 5.0));
    assertEquals(PortfolioQuoteCurrency.MIXED_MARKETS, vm.getState().getError());

    interactor.execute(new RebalanceInputData("alice", Map.of("STOCK", Double.NaN), 5.0));
    assertTrue(vm.getState().getError().contains("must be a number"));

    interactor.execute(
        new RebalanceInputData("alice", Map.of("STOCK", 100.0), Double.POSITIVE_INFINITY));
    assertTrue(vm.getState().getError().contains("Drift threshold"));

    // Tiny negative drift (-0.0001 = -0.01%) should never display "-0.0%".
    Map<String, Double> almostHundred = new LinkedHashMap<>();
    almostHundred.put("STOCK", 100.0);
    almostHundred.put("BOND", 0.0);
    interactor.execute(new RebalanceInputData("alice", almostHundred, 5.0));
    assertEquals("", vm.getState().getError());
    assertTrue(vm.getState().getWarning().contains("AAPL"));
    for (var row : vm.getState().getDriftTable()) {
      assertFalse("-0.0%".equals(row.getDrift()), "Drift should never display -0.0%");
    }

    // Direct RebalancePlanner check: sub-cent trades are filtered out.
    Portfolio tiny = new Portfolio("p3", "tiny", "Tiny");
    tiny.addTransaction(new Transaction("1", apple, TransactionType.BUY, 0.0001, 10, TRADE_DATE));
    RebalancePlanner planner = new RebalancePlanner();
    TargetAllocation target =
        new TargetAllocation(Map.of(AssetClass.STOCK, 0.5, AssetClass.BOND, 0.5));
    var plan = planner.plan(tiny, Map.of("AAPL", 10.0), target, 0.05);
    assertFalse(plan.isRebalancingNeeded());
  }
}
