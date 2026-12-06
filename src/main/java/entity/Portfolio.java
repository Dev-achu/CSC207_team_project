package entity;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A user's portfolio: the list of transactions they have entered, and the holdings that result from
 * them. A portfolio can compute its total value and its allocation by asset class, given current
 * prices.
 */
public class Portfolio {
  private final String id;
  private final String ownerUsername;
  private final String name;
  private final List<Transaction> transactions = new ArrayList<>();
  private final Map<String, Holding> holdings = new LinkedHashMap<>();

  /**
   * Creates an empty portfolio.
   *
   * @param id a unique id for this portfolio
   * @param ownerUsername the username of the user who owns this portfolio
   * @param name a display name, e.g. "My Portfolio"
   */
  public Portfolio(String id, String ownerUsername, String name) {
    this.id = id;
    this.ownerUsername = ownerUsername;
    this.name = name;
  }

  /**
   * Adds a transaction and updates the matching holding. A holding whose quantity drops to 0 is
   * removed.
   *
   * @param transaction the transaction to add
   * @throws IllegalArgumentException if the transaction sells more shares than are owned
   */
  public void addTransaction(Transaction transaction) {
    String ticker = transaction.getSecurity().getTicker();
    if (transaction.getType() == TransactionType.SELL) {
      if (transaction.getQuantity() > getQuantityOwned(ticker) + Holding.QUANTITY_EPSILON) {
        throw new IllegalArgumentException("Cannot sell more " + ticker + " than is owned.");
      }
      Holding holding = holdings.get(ticker);
      holding.removeShares(transaction.getQuantity());
      if (holding.getQuantity() == 0) {
        holdings.remove(ticker);
      }
    } else {
      Holding holding = holdings.get(ticker);
      if (holding == null) {
        holding = new Holding(transaction.getSecurity());
        holdings.put(ticker, holding);
      }
      holding.addShares(transaction.getQuantity(), transaction.getPrice());
    }
    transactions.add(transaction);
  }

  /**
   * Removes one transaction and recalculates the holdings from the transactions that remain.
   *
   * <p>A buy cannot be removed if later sells depend on its shares, because that would leave the
   * portfolio selling shares it never owned.
   *
   * @param transactionId the id of the transaction to remove
   * @return the removed transaction
   * @throws IllegalArgumentException if there is no such transaction, or removing it would make a
   *     later sell invalid
   */
  public Transaction removeTransaction(String transactionId) {
    Transaction target = null;
    for (Transaction t : transactions) {
      if (t.getId() != null && t.getId().equals(transactionId)) {
        target = t;
        break;
      }
    }
    if (target == null) {
      throw new IllegalArgumentException("No transaction with id " + transactionId + ".");
    }
    List<Transaction> remaining = new ArrayList<>(transactions);
    remaining.remove(target);
    String ticker = target.getSecurity().getTicker();
    if (lowestRunningQuantity(remaining, ticker, null) < -Holding.QUANTITY_EPSILON) {
      throw new IllegalArgumentException(
          "Removing this transaction would leave later sells of " + ticker + " without shares.");
    }
    Map<String, Holding> rebuilt = new LinkedHashMap<>();
    for (Transaction t : remaining) {
      applyTo(rebuilt, t);
    }
    transactions.remove(target);
    holdings.clear();
    holdings.putAll(rebuilt);
    return target;
  }

  /**
   * Returns how many shares of a ticker this portfolio owned at the end of the given date, counting
   * only transactions dated on or before it.
   *
   * @param ticker the ticker to look up
   * @param date the date to check
   * @return the quantity owned on that date, or 0 if none
   */
  public double getQuantityOwnedOn(String ticker, LocalDate date) {
    String normalized = normalize(ticker);
    double quantity = 0;
    for (Transaction t : chronological(transactions)) {
      if (t.getDate().isAfter(date)) {
        break;
      }
      quantity += signedQuantity(t, normalized);
    }
    return Math.max(0.0, quantity);
  }

  /**
   * Returns how many shares of a ticker could be sold on the given date without any later sell
   * selling shares that are no longer owned. This is the smallest holding of that ticker from the
   * given date onwards.
   *
   * @param ticker the ticker to look up
   * @param date the date of the planned sell
   * @return the most shares that can be sold on that date, never negative
   */
  public double getQuantitySellableOn(String ticker, LocalDate date) {
    return Math.max(0.0, lowestRunningQuantity(transactions, normalize(ticker), date));
  }

  /**
   * Replays transactions oldest first (buys before sells on the same day) and returns the smallest
   * running quantity of one ticker, looking only at the running quantity from the end of {@code
   * from} onwards (or over the whole history when {@code from} is null).
   */
  private static double lowestRunningQuantity(
      List<Transaction> history, String ticker, LocalDate from) {
    double running = 0;
    double lowest = Double.POSITIVE_INFINITY;
    boolean counting = from == null;
    for (Transaction t : chronological(history)) {
      if (!counting && t.getDate().isAfter(from)) {
        counting = true;
        lowest = Math.min(lowest, running);
      }
      running += signedQuantity(t, ticker);
      if (counting) {
        lowest = Math.min(lowest, running);
      }
    }
    // The running total at the end of the history also counts (e.g. a sell dated after every
    // trade).
    lowest = Math.min(lowest, running);
    return lowest;
  }

  private static List<Transaction> chronological(List<Transaction> history) {
    List<Transaction> sorted = new ArrayList<>(history);
    // A stable sort keeps the order trades were entered within the same day.
    sorted.sort(
        Comparator.comparing(Transaction::getDate)
            .thenComparingInt(t -> t.getType() == TransactionType.BUY ? 0 : 1));
    return sorted;
  }

  private static double signedQuantity(Transaction t, String ticker) {
    if (!t.getSecurity().getTicker().equals(ticker)) {
      return 0;
    }
    return t.getType() == TransactionType.BUY ? t.getQuantity() : -t.getQuantity();
  }

  private static String normalize(String ticker) {
    return ticker == null ? "" : ticker.trim().toUpperCase(Locale.ROOT);
  }

  /** Applies one transaction to a holdings map, the same way {@link #addTransaction} does. */
  private static void applyTo(Map<String, Holding> target, Transaction transaction) {
    String ticker = transaction.getSecurity().getTicker();
    Holding holding = target.get(ticker);
    if (transaction.getType() == TransactionType.SELL) {
      if (holding == null) {
        throw new IllegalArgumentException("Cannot sell more " + ticker + " than is owned.");
      }
      holding.removeShares(transaction.getQuantity());
      if (holding.getQuantity() == 0) {
        target.remove(ticker);
      }
    } else {
      if (holding == null) {
        holding = new Holding(transaction.getSecurity());
        target.put(ticker, holding);
      }
      holding.addShares(transaction.getQuantity(), transaction.getPrice());
    }
  }

  /**
   * Returns how many shares of the given ticker this portfolio owns.
   *
   * @param ticker the ticker to look up
   * @return the quantity owned, or 0 if none
   */
  public double getQuantityOwned(String ticker) {
    if (ticker == null) {
      return 0;
    }
    Holding holding = holdings.get(ticker.trim().toUpperCase(Locale.ROOT));
    if (holding == null) {
      return 0;
    }
    return holding.getQuantity();
  }

  /**
   * Returns the price of the most recent transaction for the given ticker. Used as a fallback when
   * a current price cannot be fetched. If two transactions have the same date, the one added last
   * wins.
   *
   * @param ticker the ticker to look up
   * @return the last traded price, or 0 if there are no transactions for it
   */
  public double getLastTradePrice(String ticker) {
    if (ticker == null) {
      return 0;
    }
    String normalized = ticker.trim().toUpperCase(Locale.ROOT);
    Transaction latest = null;
    for (Transaction t : transactions) {
      if (t.getSecurity().getTicker().equals(normalized)
          && (latest == null || !t.getDate().isBefore(latest.getDate()))) {
        latest = t;
      }
    }
    if (latest == null) {
      return 0;
    }
    return latest.getPrice();
  }

  /**
   * Returns the total market value of all holdings.
   *
   * @param prices the current price per share, keyed by ticker; every held ticker must be present
   * @return the sum of each holding's market value
   */
  public double getTotalValue(Map<String, Double> prices) {
    double total = 0;
    for (Holding holding : holdings.values()) {
      total += holding.getMarketValue(prices.get(holding.getSecurity().getTicker()));
    }
    return total;
  }

  /**
   * Returns the fraction of the portfolio's value held in each asset class. Fractions are between 0
   * and 1 and add up to 1. Asset classes with no holdings are left out. An empty portfolio returns
   * an empty map.
   *
   * @param prices the current price per share, keyed by ticker; every held ticker must be present
   * @return a map from asset class to its fraction of the total value
   */
  public Map<AssetClass, Double> getAllocation(Map<String, Double> prices) {
    Map<AssetClass, Double> allocation = new EnumMap<>(AssetClass.class);
    double total = getTotalValue(prices);
    if (total == 0) {
      return allocation;
    }
    for (Holding holding : holdings.values()) {
      AssetClass assetClass = holding.getSecurity().getAssetClass();
      double value = holding.getMarketValue(prices.get(holding.getSecurity().getTicker()));
      allocation.put(assetClass, allocation.getOrDefault(assetClass, 0.0) + value / total);
    }
    return allocation;
  }

  public String getId() {
    return id;
  }

  public String getOwnerUsername() {
    return ownerUsername;
  }

  public String getName() {
    return name;
  }

  /**
   * Returns the transactions in the order they were added.
   *
   * @return an unmodifiable list of transactions
   */
  public List<Transaction> getTransactions() {
    return Collections.unmodifiableList(transactions);
  }

  /**
   * Returns the current holdings.
   *
   * @return an unmodifiable list of holdings
   */
  public List<Holding> getHoldings() {
    return Collections.unmodifiableList(new ArrayList<>(holdings.values()));
  }
}
