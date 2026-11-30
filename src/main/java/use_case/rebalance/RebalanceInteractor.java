package use_case.rebalance;

import entity.AssetClass;
import entity.Holding;
import entity.Portfolio;
import entity.RebalanceAction;
import entity.RebalancePlan;
import entity.TargetAllocation;
import use_case.PortfolioRepository;
import use_case.dashboard.PriceUnavailableException;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * UC5 Rebalancing Planner: checks the user's target allocation, compares it
 * with the portfolio's current allocation, and, if any asset class has drifted
 * past the threshold, reports the buy and sell trades (per asset class and per
 * holding) that bring the portfolio back on target. The app never places
 * trades; it only plans them.
 *
 * <p>Error cases: targets that do not add up to 100%, negative targets,
 * unknown asset classes, an invalid threshold, and an empty portfolio. When
 * no rebalancing is needed this is reported through its own output method.
 * A failed price fetch is not an error: like UC2, the last traded price is
 * used instead and the ticker is reported as stale.</p>
 *
 * <p>The interactor only orchestrates; the trade calculation itself lives in
 * {@link RebalancePlanner} (Single Responsibility). All collaborators are
 * passed in as interfaces (Dependency Inversion).</p>
 */
public class RebalanceInteractor implements RebalanceInputBoundary {
    /** How far (in percentage points) the targets may be from 100% to allow for rounding. */
    private static final double PERCENT_SUM_TOLERANCE = 0.01;

    private final PortfolioRepository portfolioRepository;
    private final RebalanceStockDataAccessInterface stockDataAccess;
    private final RebalanceOutputBoundary presenter;
    private final RebalancePlanner planner;

    /**
     * Creates the interactor with the default planner.
     *
     * @param portfolioRepository where the user's portfolio is loaded from
     * @param stockDataAccess     the source of current prices
     * @param presenter           where results are sent
     */
    public RebalanceInteractor(PortfolioRepository portfolioRepository,
                               RebalanceStockDataAccessInterface stockDataAccess,
                               RebalanceOutputBoundary presenter) {
        this(portfolioRepository, stockDataAccess, presenter, new RebalancePlanner());
    }

    /**
     * Creates the interactor with a specific planner (useful for swapping in
     * a different rebalancing strategy).
     *
     * @param portfolioRepository where the user's portfolio is loaded from
     * @param stockDataAccess     the source of current prices
     * @param presenter           where results are sent
     * @param planner             computes the trades
     */
    public RebalanceInteractor(PortfolioRepository portfolioRepository,
                               RebalanceStockDataAccessInterface stockDataAccess,
                               RebalanceOutputBoundary presenter,
                               RebalancePlanner planner) {
        this.portfolioRepository = portfolioRepository;
        this.stockDataAccess = stockDataAccess;
        this.presenter = presenter;
        this.planner = planner;
    }

    @Override
    public void execute(RebalanceInputData inputData) {
        // 1. Check the targets and threshold before touching any data.
        Map<AssetClass, Double> targetPercentages = new EnumMap<>(AssetClass.class);
        String targetError = parseTargets(inputData.getTargetPercentages(), targetPercentages);
        if (targetError != null) {
            presenter.prepareFailView(targetError);
            return;
        }
        double thresholdPercent = inputData.getDriftThresholdPercent();
        if (Double.isNaN(thresholdPercent) || thresholdPercent < 0 || thresholdPercent >= 100) {
            presenter.prepareFailView("Drift threshold must be at least 0% and less than 100%.");
            return;
        }
        TargetAllocation target = new TargetAllocation(toFractions(targetPercentages));

        // 2. Load the user's portfolio; an empty one cannot be rebalanced.
        Portfolio portfolio = portfolioRepository.findByOwner(inputData.getUsername());
        if (portfolio == null || portfolio.getHoldings().isEmpty()) {
            presenter.prepareFailView("Your portfolio is empty. Add holdings before planning a rebalance.");
            return;
        }
        if (use_case.PortfolioQuoteCurrency.mixesMarkets(portfolio.getHoldings().stream()
                .map(holding -> holding.getSecurity().getTicker()))) {
            presenter.prepareFailView(use_case.PortfolioQuoteCurrency.MIXED_MARKETS);
            return;
        }

        // 3. Get a current price for every holding, falling back to the last traded price.
        Map<String, Double> prices = new HashMap<>();
        List<String> stalePriceTickers = new ArrayList<>();
        for (Holding holding : portfolio.getHoldings()) {
            String ticker = holding.getSecurity().getTicker();
            try {
                use_case.MarketPriceSource.Price price = stockDataAccess.getMarketPrice(ticker);
                prices.put(ticker, price.close);
                if (price.saved) {
                    stalePriceTickers.add(ticker);
                }
            } catch (PriceUnavailableException e) {
                prices.put(ticker, portfolio.getLastTradePrice(ticker));
                stalePriceTickers.add(ticker);
            }
        }
        if (portfolio.getTotalValue(prices) <= 0) {
            presenter.prepareFailView("Your portfolio is empty. Add holdings before planning a rebalance.");
            return;
        }

        // 4. Compute the plan and report it.
        RebalancePlan plan = planner.plan(portfolio, prices, target, thresholdPercent / 100);
        RebalanceOutputData outputData = toOutputData(plan, stalePriceTickers);
        if (plan.isRebalancingNeeded()) {
            presenter.prepareSuccessView(outputData);
        } else {
            presenter.prepareNoRebalanceNeededView(outputData);
        }
    }

    /**
     * Converts the user's text keys to asset classes and checks the target rules.
     *
     * @param raw    the targets as entered, keyed by asset class name
     * @param parsed receives the valid targets, in percent
     * @return an error message, or null if the targets are valid
     */
    private static String parseTargets(Map<String, Double> raw, Map<AssetClass, Double> parsed) {
        if (raw.isEmpty()) {
            return "Please enter at least one target.";
        }
        double sum = 0;
        for (Map.Entry<String, Double> entry : raw.entrySet()) {
            String name = entry.getKey() == null ? "" : entry.getKey().trim().toUpperCase(Locale.ROOT);
            AssetClass assetClass;
            try {
                assetClass = AssetClass.valueOf(name);
            } catch (IllegalArgumentException e) {
                return "Unknown asset class: " + entry.getKey() + ". Use one of STOCK, BOND, COMMODITY, CASH.";
            }
            if (parsed.containsKey(assetClass)) {
                return "Target for " + assetClass + " was entered more than once.";
            }
            Double percent = entry.getValue();
            if (percent == null || percent.isNaN() || percent.isInfinite()) {
                return "Target for " + assetClass + " must be a number.";
            }
            if (percent < 0) {
                return "Target for " + assetClass + " cannot be negative.";
            }
            parsed.put(assetClass, percent);
            sum += percent;
        }
        if (Math.abs(sum - 100) > PERCENT_SUM_TOLERANCE) {
            return String.format(Locale.ROOT, "Targets must add up to 100%% (they add up to %.2f%%).", sum);
        }
        return null;
    }

    /** Converts percentages (0 to 100) to the fractions (0 to 1) used by the entities. */
    private static Map<AssetClass, Double> toFractions(Map<AssetClass, Double> percentages) {
        Map<AssetClass, Double> fractions = new EnumMap<>(AssetClass.class);
        for (Map.Entry<AssetClass, Double> entry : percentages.entrySet()) {
            fractions.put(entry.getKey(), entry.getValue() / 100);
        }
        return fractions;
    }

    /** Copies the plan into plain values for the presenter. */
    private static RebalanceOutputData toOutputData(RebalancePlan plan, List<String> stalePriceTickers) {
        Map<String, Double> current = new LinkedHashMap<>();
        Map<String, Double> target = new LinkedHashMap<>();
        Map<String, Double> drift = new LinkedHashMap<>();
        for (Map.Entry<AssetClass, Double> entry : plan.getDriftSummary().entrySet()) {
            String name = entry.getKey().name();
            current.put(name, plan.getCurrentWeight(entry.getKey()));
            target.put(name, plan.getTargetWeight(entry.getKey()));
            drift.put(name, entry.getValue());
        }
        return new RebalanceOutputData(plan.getTotalValue(), plan.getDriftThreshold(),
                current, target, drift,
                toSummaries(plan.getAssetClassActions()), toSummaries(plan.getHoldingActions()),
                new ArrayList<>(stalePriceTickers));
    }

    private static List<RebalanceActionSummary> toSummaries(List<RebalanceAction> actions) {
        List<RebalanceActionSummary> summaries = new ArrayList<>();
        for (RebalanceAction action : actions) {
            String ticker = action.isForHolding() ? action.getSecurity().getTicker() : "";
            summaries.add(new RebalanceActionSummary(action.getAssetClass().name(), ticker,
                    action.getSide().name(), action.getAmount(), action.getQuantity()));
        }
        return summaries;
    }
}
