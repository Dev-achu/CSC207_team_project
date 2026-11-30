package data_access;

import entity.AssetClass;
import entity.Security;
import use_case.dashboard.DashboardStockDataAccessInterface;
import use_case.dashboard.PriceUnavailableException;
import use_case.rebalance.RebalanceStockDataAccessInterface;

import java.util.HashMap;
import java.util.Map;

/**
 * A fixed set of securities with made-up prices, for running the app during
 * development and demos without using any Alpha Vantage requests.
 * The prices are examples only and are not real market data.
 *
 * <p>Because the use cases depend on interfaces, this class can be swapped
 * with {@code AlphaVantageStockDataAccess} in the app's wiring without
 * changing any interactor.</p>
 */
public class DemoStockDataAccess implements DashboardStockDataAccessInterface,
        RebalanceStockDataAccessInterface {
    private final Map<String, Security> securities = new HashMap<>();
    private final Map<String, Double> prices = new HashMap<>();

    /** Creates the demo data source with a few stocks, bonds and a commodity. */
    public DemoStockDataAccess() {
        add("AAPL", "Apple Inc.", AssetClass.STOCK, 190.00);
        add("MSFT", "Microsoft Corp.", AssetClass.STOCK, 420.00);
        add("GOOGL", "Alphabet Inc.", AssetClass.STOCK, 170.00);
        add("SPY", "SPDR S&P 500 ETF", AssetClass.STOCK, 600.00);
        add("BND", "Vanguard Total Bond Market ETF", AssetClass.BOND, 72.00);
        add("TLT", "iShares 20+ Year Treasury Bond ETF", AssetClass.BOND, 92.00);
        add("GLD", "SPDR Gold Shares", AssetClass.COMMODITY, 240.00);
    }

    private void add(String ticker, String name, AssetClass assetClass, double price) {
        securities.put(ticker, new Security(ticker, name, assetClass));
        prices.put(ticker, price);
    }

    @Override
    public Security findSecurity(String ticker) {
        return securities.get(ticker);
    }

    @Override
    public double getCurrentPrice(String ticker) throws PriceUnavailableException {
        Double price = prices.get(ticker);
        if (price == null) {
            throw new PriceUnavailableException("No demo price for " + ticker + ".");
        }
        return price;
    }
}
