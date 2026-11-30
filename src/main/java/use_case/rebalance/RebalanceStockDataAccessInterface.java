package use_case.rebalance;

import use_case.dashboard.PriceUnavailableException;
import use_case.MarketPriceSource;

/**
 * The market data the Rebalancing Planner use case needs: the current price
 * of each holding. Kept to one method on purpose (Interface Segregation).
 * The signature matches {@code DashboardStockDataAccessInterface#getCurrentPrice},
 * so the shared Alpha Vantage gateway implements both and UC5 reuses its
 * cached quotes.
 */
public interface RebalanceStockDataAccessInterface extends MarketPriceSource {

    /**
     * Returns the current price per share of a security.
     *
     * @param ticker the ticker symbol in upper case
     * @return the current price
     * @throws PriceUnavailableException if the price cannot be fetched right now
     */
    double getCurrentPrice(String ticker) throws PriceUnavailableException;
}
