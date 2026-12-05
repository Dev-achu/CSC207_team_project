package entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Edge-case tests across core entities: Security, Transaction, Holding, Portfolio, Rebalance. */
class EntityEdgeCasesTest {

  @Test
  void securityNormalizesValidatesAndImplementsValueEquality() {
    Security a1 = new Security(" aapl ", "Apple Inc.", AssetClass.STOCK);
    Security a2 = new Security("AAPL", "Apple", AssetClass.STOCK);
    Security msft = new Security("MSFT", "Microsoft", AssetClass.STOCK);

    assertEquals("AAPL", a1.getTicker());
    assertEquals("Apple Inc.", a1.getName());
    assertEquals(AssetClass.STOCK, a1.getAssetClass());
    assertEquals(a1, a1);
    assertEquals(a1, a2);
    assertEquals(a1.hashCode(), a2.hashCode());
    assertNotEquals(a1, msft);
    assertNotEquals(a1, null);
    assertNotEquals(a1, "AAPL");
    assertTrue(a1.toString().contains("AAPL"));

    assertThrows(IllegalArgumentException.class, () -> new Security(null, "X", AssetClass.STOCK));
    assertThrows(IllegalArgumentException.class, () -> new Security("  ", "X", AssetClass.STOCK));
    assertThrows(IllegalArgumentException.class, () -> new Security("AAPL", "X", null));
  }

  @Test
  void transactionRejectsNullsZeroNegativeAndNonFiniteValues() {
    Security apple = new Security("AAPL", "Apple Inc.", AssetClass.STOCK);
    LocalDate date = LocalDate.of(2026, 1, 10);

    assertThrows(
        IllegalArgumentException.class,
        () -> new Transaction("1", null, TransactionType.BUY, 1, 100, date));
    assertThrows(
        IllegalArgumentException.class, () -> new Transaction("1", apple, null, 1, 100, date));
    assertThrows(
        IllegalArgumentException.class,
        () -> new Transaction("1", apple, TransactionType.BUY, 1, 100, null));
    assertThrows(
        IllegalArgumentException.class,
        () -> new Transaction("1", apple, TransactionType.BUY, 0, 100, date));
    assertThrows(
        IllegalArgumentException.class,
        () -> new Transaction("1", apple, TransactionType.BUY, Double.NaN, 100, date));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new Transaction(
                "1", apple, TransactionType.BUY, Double.POSITIVE_INFINITY, 100, date));
    assertThrows(
        IllegalArgumentException.class,
        () -> new Transaction("1", apple, TransactionType.BUY, 1, Double.NaN, date));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new Transaction(
                "1", apple, TransactionType.BUY, 1, Double.POSITIVE_INFINITY, date));
  }

  @Test
  void portfolioHandlesFractionalSellAllWithoutFloatingPointDust() {
    Security apple = new Security("AAPL", "Apple Inc.", AssetClass.STOCK);
    LocalDate d1 = LocalDate.of(2026, 1, 10);
    LocalDate d2 = LocalDate.of(2026, 1, 11);
    LocalDate d3 = LocalDate.of(2026, 1, 12);

    // 0.3 - 0.1 = 0.19999999999999998 in IEEE-754; selling the remaining 0.2 must succeed.
    Portfolio portfolio = new Portfolio("p1", "alice", "My Portfolio");
    portfolio.addTransaction(new Transaction("t1", apple, TransactionType.BUY, 0.3, 100, d1));
    portfolio.addTransaction(new Transaction("t2", apple, TransactionType.SELL, 0.1, 110, d2));
    portfolio.addTransaction(new Transaction("t3", apple, TransactionType.SELL, 0.2, 120, d3));
    assertTrue(portfolio.getHoldings().isEmpty());
    assertEquals(0.0, portfolio.getQuantityOwned("aapl"), 1e-9);
    assertEquals(120.0, portfolio.getLastTradePrice(" aapl "), 1e-9);
    assertEquals(0.0, portfolio.getQuantityOwned(null));
    assertEquals(0.0, portfolio.getLastTradePrice(null));

    // 0.1 + 0.2 - 0.3 = 5.55e-17 in IEEE-754; holding must be cleanly removed.
    Portfolio p2 = new Portfolio("p2", "alice", "Fractional");
    p2.addTransaction(new Transaction("t1", apple, TransactionType.BUY, 0.1, 100, d1));
    p2.addTransaction(new Transaction("t2", apple, TransactionType.BUY, 0.2, 130, d2));
    p2.addTransaction(new Transaction("t3", apple, TransactionType.SELL, 0.3, 140, d3));
    assertTrue(p2.getHoldings().isEmpty());
  }

  @Test
  void partialSellPreservesAverageCostAndReturnsUnmodifiableLists() {
    Security apple = new Security("AAPL", "Apple Inc.", AssetClass.STOCK);
    Portfolio portfolio = new Portfolio("p1", "alice", "Main");
    portfolio.addTransaction(
        new Transaction("1", apple, TransactionType.BUY, 10, 100, LocalDate.of(2026, 1, 1)));
    portfolio.addTransaction(
        new Transaction("2", apple, TransactionType.BUY, 10, 200, LocalDate.of(2026, 1, 2)));
    portfolio.addTransaction(
        new Transaction("3", apple, TransactionType.SELL, 5, 250, LocalDate.of(2026, 1, 3)));

    assertEquals("p1", portfolio.getId());
    assertEquals("alice", portfolio.getOwnerUsername());
    assertEquals("Main", portfolio.getName());
    Holding holding = portfolio.getHoldings().get(0);
    assertEquals(15.0, holding.getQuantity(), 1e-9);
    assertEquals(150.0, holding.getAverageCost(), 1e-9);
    assertEquals(3000.0, holding.getMarketValue(200), 1e-9);
    assertThrows(
        UnsupportedOperationException.class, () -> portfolio.getTransactions().clear());
    assertThrows(UnsupportedOperationException.class, () -> portfolio.getHoldings().clear());
  }

  @Test
  void rebalanceActionAndPlanExposeImmutableDetails() {
    Security apple = new Security("AAPL", "Apple Inc.", AssetClass.STOCK);
    RebalanceAction classAction =
        RebalanceAction.forAssetClass(AssetClass.STOCK, TransactionType.SELL, 500);
    RebalanceAction holdingAction =
        RebalanceAction.forHolding(apple, TransactionType.SELL, 500, 200);

    assertFalse(classAction.isForHolding());
    assertEquals(TransactionType.SELL, classAction.getSide());
    assertTrue(holdingAction.isForHolding());
    assertEquals(apple, holdingAction.getSecurity());
    assertEquals(2.5, holdingAction.getQuantity(), 1e-9);
    assertThrows(
        IllegalArgumentException.class,
        () -> RebalanceAction.forHolding(null, TransactionType.BUY, 100, 50));
    assertThrows(
        IllegalArgumentException.class,
        () -> RebalanceAction.forHolding(apple, null, 100, 50));
    assertThrows(
        IllegalArgumentException.class,
        () -> RebalanceAction.forHolding(apple, TransactionType.BUY, 100, 0));

    Map<AssetClass, Double> current = new EnumMap<>(AssetClass.class);
    current.put(AssetClass.STOCK, 0.8);
    current.put(AssetClass.BOND, 0.2);
    Map<AssetClass, Double> target = new EnumMap<>(AssetClass.class);
    target.put(AssetClass.STOCK, 0.6);
    target.put(AssetClass.BOND, 0.4);
    RebalancePlan plan =
        new RebalancePlan(
            2500, 0.05, current, target, List.of(classAction), List.of(holdingAction));

    assertTrue(plan.isRebalancingNeeded());
    assertEquals(2500.0, plan.getTotalValue(), 1e-9);
    assertEquals(0.05, plan.getDriftThreshold(), 1e-9);
    assertEquals(0.8, plan.getCurrentWeight(AssetClass.STOCK), 1e-9);
    assertEquals(0.4, plan.getTargetWeight(AssetClass.BOND), 1e-9);
    assertEquals(0.2, plan.getMaxAbsoluteDrift(), 1e-9);
    assertEquals(1, plan.getAssetClassActions().size());
    assertEquals(1, plan.getHoldingActions().size());
    assertThrows(
        UnsupportedOperationException.class, () -> plan.getAssetClassActions().clear());
    assertThrows(
        UnsupportedOperationException.class, () -> plan.getHoldingActions().clear());
  }

  @Test
  void stockMetricsAndPricePointValidateFields() {
    StockMetrics empty = new StockMetrics(null, null, null);
    assertTrue(empty.getPriceToEarnings().isEmpty());
    assertTrue(empty.getWeek52Low().isEmpty());
    assertTrue(empty.getWeek52High().isEmpty());

    StockMetrics full = new StockMetrics(24.5, 150.0, 210.0);
    assertEquals(24.5, full.getPriceToEarnings().orElseThrow(), 1e-9);
    assertEquals(150.0, full.getWeek52Low().orElseThrow(), 1e-9);
    assertEquals(210.0, full.getWeek52High().orElseThrow(), 1e-9);

    LocalDate today = LocalDate.of(2026, 5, 1);
    assertThrows(IllegalArgumentException.class, () -> new PricePoint(today, Double.NaN));
    assertThrows(
        IllegalArgumentException.class, () -> new PricePoint(today, Double.POSITIVE_INFINITY));
    assertThrows(IllegalArgumentException.class, () -> new PricePoint(today, 0));
  }
}
