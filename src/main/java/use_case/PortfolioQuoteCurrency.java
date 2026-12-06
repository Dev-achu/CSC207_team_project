package use_case;

import entity.Security;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Prevents cross-market price aggregation until explicit FX conversion is supported. */
public final class PortfolioQuoteCurrency {
  public static final String MIXED_MARKETS =
      "Portfolio includes securities from different quote markets. Currency conversion is"
          + " unavailable.";
  private static final Set<String> NORTH_AMERICAN_CLASSES =
      Set.of("BRK.A", "BRK.B", "BF.A", "BF.B");

  private PortfolioQuoteCurrency() {}

  /** Recognizes Toronto aliases and keeps other exchange suffixes separate from US quotes. */
  public static boolean mixesMarkets(Stream<String> tickers) {
    if (tickers == null) {
      return false;
    }
    return tickers
            .filter(ticker -> ticker != null && !ticker.isBlank())
            // Cash has no quote market, so it can sit beside US or Canadian holdings.
            .filter(ticker -> !Security.isCashTicker(ticker))
            .map(PortfolioQuoteCurrency::market)
            .collect(Collectors.toSet())
            .size()
        > 1;
  }

  private static String market(String ticker) {
    String symbol = ticker.strip().toUpperCase(Locale.ROOT);
    if (symbol.equals("XIU")
        || symbol.endsWith(".TO")
        || symbol.endsWith(".TRT")
        || symbol.equals("CAD")) {
      return "CAD";
    }
    int suffix = symbol.lastIndexOf('.');
    return suffix < 0 || NORTH_AMERICAN_CLASSES.contains(symbol) ? "USD" : symbol.substring(suffix);
  }
}
