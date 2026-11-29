package entity;

import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for the UC5 entities: TargetAllocation, RebalanceAction and RebalancePlan.
 */
class TargetAllocationTest {
    private static final double DELTA = 1e-9;

    private static Map<AssetClass, Double> weights(double stock, double bond) {
        Map<AssetClass, Double> weights = new EnumMap<>(AssetClass.class);
        weights.put(AssetClass.STOCK, stock);
        weights.put(AssetClass.BOND, bond);
        return weights;
    }

    @Test
    void validTargetsAreStoredAndMissingClassesAreZero() {
        TargetAllocation target = new TargetAllocation(weights(0.6, 0.4));

        assertEquals(0.6, target.getWeight(AssetClass.STOCK), DELTA);
        assertEquals(0.4, target.getWeight(AssetClass.BOND), DELTA);
        assertEquals(0, target.getWeight(AssetClass.CASH), DELTA);
        assertEquals(2, target.getWeights().size());
    }

    @Test
    void targetsMustAddUpTo100Percent() {
        assertThrows(IllegalArgumentException.class, () -> new TargetAllocation(weights(0.6, 0.3)));
        assertThrows(IllegalArgumentException.class, () -> new TargetAllocation(weights(0.6, 0.5)));
    }

    @Test
    void smallRoundingErrorIsAllowed() {
        TargetAllocation target = new TargetAllocation(weights(1.0 / 3, 2.0 / 3));

        assertEquals(1.0 / 3, target.getWeight(AssetClass.STOCK), DELTA);
    }

    @Test
    void negativeTargetIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new TargetAllocation(weights(1.2, -0.2)));
    }

    @Test
    void emptyOrNullTargetsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new TargetAllocation(null));
        assertThrows(IllegalArgumentException.class,
                () -> new TargetAllocation(new EnumMap<>(AssetClass.class)));
    }

    @Test
    void targetAllocationIsNotChangedByLaterEditsToTheInputMap() {
        Map<AssetClass, Double> input = weights(0.6, 0.4);
        TargetAllocation target = new TargetAllocation(input);
        input.put(AssetClass.STOCK, 0.9);

        assertEquals(0.6, target.getWeight(AssetClass.STOCK), DELTA);
        assertThrows(UnsupportedOperationException.class,
                () -> target.getWeights().put(AssetClass.CASH, 0.1));
    }

    @Test
    void holdingActionWorksOutShareQuantity() {
        Security apple = new Security("AAPL", "Apple Inc.", AssetClass.STOCK);
        RebalanceAction action = RebalanceAction.forHolding(apple, TransactionType.SELL, 300, 150);

        assertTrue(action.isForHolding());
        assertEquals(AssetClass.STOCK, action.getAssetClass());
        assertEquals(2, action.getQuantity(), DELTA);
        assertEquals(300, action.getAmount(), DELTA);
    }

    @Test
    void assetClassActionHasNoSecurity() {
        RebalanceAction action = RebalanceAction.forAssetClass(AssetClass.BOND, TransactionType.BUY, 100);

        assertFalse(action.isForHolding());
        assertNull(action.getSecurity());
        assertEquals(0, action.getQuantity(), DELTA);
    }

    @Test
    void actionRejectsNonPositiveAmountOrPrice() {
        Security apple = new Security("AAPL", "Apple Inc.", AssetClass.STOCK);
        assertThrows(IllegalArgumentException.class,
                () -> RebalanceAction.forAssetClass(AssetClass.STOCK, TransactionType.BUY, 0));
        assertThrows(IllegalArgumentException.class,
                () -> RebalanceAction.forHolding(apple, TransactionType.BUY, 100, 0));
        assertThrows(IllegalArgumentException.class,
                () -> RebalanceAction.forAssetClass(null, TransactionType.BUY, 10));
    }

    @Test
    void planReportsDriftForHeldAndTargetedClasses() {
        Map<AssetClass, Double> current = new EnumMap<>(AssetClass.class);
        current.put(AssetClass.STOCK, 0.8);
        current.put(AssetClass.COMMODITY, 0.2);
        RebalancePlan plan = new RebalancePlan(1000, 0.05, current, weights(0.6, 0.4), List.of(), List.of());

        Map<AssetClass, Double> drift = plan.getDriftSummary();
        assertEquals(0.2, drift.get(AssetClass.STOCK), DELTA);
        assertEquals(-0.4, drift.get(AssetClass.BOND), DELTA);
        assertEquals(0.2, drift.get(AssetClass.COMMODITY), DELTA);
        assertFalse(drift.containsKey(AssetClass.CASH));
        assertEquals(0.4, plan.getMaxAbsoluteDrift(), DELTA);
        assertFalse(plan.isRebalancingNeeded());
    }
}
