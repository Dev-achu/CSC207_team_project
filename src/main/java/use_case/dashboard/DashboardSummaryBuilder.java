package use_case.dashboard;

import entity.AssetClass;
import entity.Holding;
import entity.Portfolio;
import use_case.MarketPriceSource;
import use_case.PortfolioQuoteCurrency;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the dashboard output data for a portfolio: current prices, total value,
 * allocation and one summary per holding. Shared by the dashboard interactors so
 * that adding a transaction and loading the dashboard always report the same way.
 */
final class DashboardSummaryBuilder {

    private DashboardSummaryBuilder() {
    }

    /**
     * Prices every holding and summarizes the portfolio. When a current price
     * cannot be fetched, the last traded price is used and the ticker is
     * reported as stale.
     *
     * @param portfolio       the portfolio to summarize
     * @param stockDataAccess where current prices come from
     * @return the dashboard data for the presenter
     */
    static AddTransactionOutputData build(Portfolio portfolio,
                                          DashboardStockDataAccessInterface stockDataAccess) {
        // Get a current price for every holding, falling back to the last traded price.
        Map<String, Double> prices = new HashMap<>();
        List<String> stalePriceTickers = new ArrayList<>();
        for (Holding holding : portfolio.getHoldings()) {
            String ticker = holding.getSecurity().getTicker();
            try {
                MarketPriceSource.Price price = stockDataAccess.getMarketPrice(ticker);
                prices.put(ticker, price.close);
                if (price.saved) {
                    stalePriceTickers.add(ticker);
                }
            } catch (PriceUnavailableException e) {
                prices.put(ticker, portfolio.getLastTradePrice(ticker));
                stalePriceTickers.add(ticker);
            }
        }

        // One row per holding, priced with the price chosen above.
        List<HoldingSummary> summaries = new ArrayList<>();
        for (Holding holding : portfolio.getHoldings()) {
            String ticker = holding.getSecurity().getTicker();
            double price = prices.get(ticker);
            summaries.add(new HoldingSummary(ticker, holding.getSecurity().getAssetClass().name(),
                    holding.getQuantity(), price, holding.getMarketValue(price)));
        }

        double totalValue = portfolio.getTotalValue(prices);
        Map<String, Double> allocation = new LinkedHashMap<>();
        for (Map.Entry<AssetClass, Double> entry : portfolio.getAllocation(prices).entrySet()) {
            allocation.put(entry.getKey().name(), entry.getValue());
        }

        return new AddTransactionOutputData(totalValue, allocation, summaries, stalePriceTickers);
    }

    /**
     * Returns the dashboard data for a user who has no holdings yet.
     *
     * @return an output with a total of 0 and no holdings
     */
    static AddTransactionOutputData empty() {
        return new AddTransactionOutputData(0, new LinkedHashMap<>(), new ArrayList<>(), new ArrayList<>());
    }

    /** Reports an unavailable total while still allowing a trade to have succeeded. */
    static AddTransactionOutputData mixedMarkets() {
        return new AddTransactionOutputData(0, Map.of(), List.of(), List.of(), PortfolioQuoteCurrency.MIXED_MARKETS);
    }
}
