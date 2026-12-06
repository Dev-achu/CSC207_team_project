package use_case.dashboard;

import entity.AssetClass;
import entity.Holding;
import entity.Portfolio;
<<<<<<< HEAD
import entity.Transaction;
=======
import entity.Security;
>>>>>>> main
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import use_case.MarketPriceSource;
import use_case.PortfolioQuoteCurrency;

/**
 * Builds the dashboard output data for a portfolio: current prices, total value, allocation and one
 * summary per holding. Shared by the dashboard interactors so that adding a transaction and loading
 * the dashboard always report the same way.
 */
final class DashboardSummaryBuilder {

  private DashboardSummaryBuilder() {}

  /**
   * Prices every holding and summarizes the portfolio. When a current price cannot be fetched, the
   * last traded price is used and the ticker is reported as stale.
   *
   * @param portfolio the portfolio to summarize
   * @param stockDataAccess where current prices come from
   * @return the dashboard data for the presenter
   */
  static AddTransactionOutputData build(
      Portfolio portfolio, DashboardStockDataAccessInterface stockDataAccess) {
    // Get a current price for every holding, falling back to the last traded price.
    Map<String, Double> prices = new HashMap<>();
    List<String> stalePriceTickers = new ArrayList<>();
    for (Holding holding : portfolio.getHoldings()) {
      String ticker = holding.getSecurity().getTicker();
      if (holding.getSecurity().isCash()) {
        prices.put(ticker, Security.CASH_PRICE);
        continue;
      }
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
      summaries.add(
          new HoldingSummary(
              ticker,
              holding.getSecurity().getAssetClass().name(),
              holding.getQuantity(),
              price,
              holding.getMarketValue(price),
              holding.getAverageCost()));
    }

    double totalValue = portfolio.getTotalValue(prices);
    Map<String, Double> allocation = new LinkedHashMap<>();
    for (Map.Entry<AssetClass, Double> entry : portfolio.getAllocation(prices).entrySet()) {
      allocation.put(entry.getKey().name(), entry.getValue());
    }

    return new AddTransactionOutputData(
        totalValue, allocation, summaries, stalePriceTickers, "", history(portfolio));
  }

  /**
   * Summarizes every trade in a portfolio, newest first. Trades on the same date keep the reverse
   * of the order they were entered, so the latest entry is on top.
   *
   * @param portfolio the portfolio, or null for none
   * @return the trade summaries
   */
  static List<TransactionSummary> history(Portfolio portfolio) {
    List<TransactionSummary> trades = new ArrayList<>();
    if (portfolio == null) {
      return trades;
    }
    List<Transaction> entered = portfolio.getTransactions();
    for (int i = entered.size() - 1; i >= 0; i--) {
      Transaction t = entered.get(i);
      trades.add(
          new TransactionSummary(
              t.getId(),
              t.getDate(),
              t.getType().name(),
              t.getSecurity().getTicker(),
              t.getQuantity(),
              t.getPrice()));
    }
    // A stable sort keeps the newest-entered-first order within one date.
    trades.sort(Comparator.comparing(TransactionSummary::getDate).reversed());
    return trades;
  }

  /**
   * Returns the dashboard data for a user who has no holdings yet.
   *
   * @return an output with a total of 0 and no holdings
   */
  static AddTransactionOutputData empty() {
    return new AddTransactionOutputData(
        0, new LinkedHashMap<>(), new ArrayList<>(), new ArrayList<>());
  }

  /**
   * Reports an unavailable total while still allowing a trade to have succeeded. The history is
   * still shown, so the user can delete the trade that mixed the markets.
   *
   * @param portfolio the portfolio whose trades to list
   * @return an output with no total, no holdings and the full history
   */
  static AddTransactionOutputData mixedMarkets(Portfolio portfolio) {
    return new AddTransactionOutputData(
        0,
        Map.of(),
        List.of(),
        List.of(),
        PortfolioQuoteCurrency.MIXED_MARKETS,
        history(portfolio));
  }
}
