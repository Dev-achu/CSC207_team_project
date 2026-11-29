package use_case.rebalance;

import entity.AssetClass;
import entity.Holding;
import entity.Portfolio;
import entity.RebalanceAction;
import entity.RebalancePlan;
import entity.Security;
import entity.TargetAllocation;
import entity.TransactionType;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Works out the buy and sell trades that bring a portfolio back to its target
 * allocation. This is the pure calculation behind UC5; it does no input
 * validation, data access or presentation, so it can be tested on its own
 * (Single Responsibility). The interactor decides when to call it.
 *
 * <p>Rules:</p>
 * <ul>
 *     <li>Drift for an asset class is its current weight minus its target weight.</li>
 *     <li>If no asset class has drifted by more than the threshold, the plan has no actions.</li>
 *     <li>Otherwise every asset class is brought exactly back to target, so the total
 *         bought equals the total sold (the plan does not need new cash).</li>
 *     <li>An asset class trade is split across that class's holdings in proportion to
 *         their market value. A class with no holdings (e.g. a new BOND target) only
 *         gets an asset-class-level action, since there is no holding to suggest.</li>
 * </ul>
 */
public class RebalancePlanner {
    /** Trades smaller than one cent are rounding noise and are left out of the plan. */
    static final double MIN_TRADE_AMOUNT = 0.01;

    /** Small allowance so that a drift exactly equal to the threshold does not trigger a rebalance. */
    private static final double DRIFT_EPSILON = 1e-9;

    /**
     * Builds a rebalancing plan.
     *
     * @param portfolio      the portfolio to rebalance; must have a positive total value
     * @param prices         the current price per share, keyed by ticker; every held ticker must be present
     * @param target         the target allocation
     * @param driftThreshold the largest drift (as a fraction, e.g. 0.05 for 5%) tolerated without rebalancing
     * @return the plan; it has no actions if no rebalancing is needed
     */
    public RebalancePlan plan(Portfolio portfolio, Map<String, Double> prices,
                              TargetAllocation target, double driftThreshold) {
        double totalValue = portfolio.getTotalValue(prices);
        Map<AssetClass, Double> currentWeights = portfolio.getAllocation(prices);
        Map<AssetClass, Double> targetWeights = target.getWeights();

        // 1. Decide whether any asset class is far enough off target to act on.
        RebalancePlan driftOnly = new RebalancePlan(totalValue, driftThreshold,
                currentWeights, targetWeights, List.of(), List.of());
        if (driftOnly.getMaxAbsoluteDrift() <= driftThreshold + DRIFT_EPSILON) {
            return driftOnly;
        }

        // 2. Bring every asset class back to its target value.
        Map<AssetClass, Double> currentValues = valueByAssetClass(portfolio, prices);
        List<RebalanceAction> classActions = new ArrayList<>();
        List<RebalanceAction> holdingActions = new ArrayList<>();
        for (AssetClass assetClass : AssetClass.values()) {
            double currentValue = currentValues.getOrDefault(assetClass, 0.0);
            double targetValue = target.getWeight(assetClass) * totalValue;
            double difference = targetValue - currentValue;
            if (Math.abs(difference) < MIN_TRADE_AMOUNT) {
                continue;
            }
            TransactionType side = difference > 0 ? TransactionType.BUY : TransactionType.SELL;
            double amount = Math.abs(difference);
            classActions.add(RebalanceAction.forAssetClass(assetClass, side, amount));
            holdingActions.addAll(splitAcrossHoldings(portfolio, prices, assetClass, currentValue, side, amount));
        }

        return new RebalancePlan(totalValue, driftThreshold, currentWeights, targetWeights,
                classActions, holdingActions);
    }

    /**
     * Returns the total market value held in each asset class.
     */
    private static Map<AssetClass, Double> valueByAssetClass(Portfolio portfolio, Map<String, Double> prices) {
        Map<AssetClass, Double> values = new EnumMap<>(AssetClass.class);
        for (Holding holding : portfolio.getHoldings()) {
            AssetClass assetClass = holding.getSecurity().getAssetClass();
            double value = holding.getMarketValue(prices.get(holding.getSecurity().getTicker()));
            values.put(assetClass, values.getOrDefault(assetClass, 0.0) + value);
        }
        return values;
    }

    /**
     * Splits one asset class trade across the holdings in that class, in
     * proportion to each holding's market value.
     *
     * @return the per-holding actions, or an empty list if the class has no holdings
     */
    private static List<RebalanceAction> splitAcrossHoldings(Portfolio portfolio, Map<String, Double> prices,
                                                             AssetClass assetClass, double classValue,
                                                             TransactionType side, double amount) {
        List<RebalanceAction> actions = new ArrayList<>();
        if (classValue <= 0) {
            return actions;
        }
        for (Holding holding : portfolio.getHoldings()) {
            Security security = holding.getSecurity();
            if (security.getAssetClass() != assetClass) {
                continue;
            }
            double price = prices.get(security.getTicker());
            double share = holding.getMarketValue(price) / classValue;
            double holdingAmount = amount * share;
            if (holdingAmount >= MIN_TRADE_AMOUNT && price > 0) {
                actions.add(RebalanceAction.forHolding(security, side, holdingAmount, price));
            }
        }
        return actions;
    }
}
