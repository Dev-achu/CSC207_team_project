package use_case;

import use_case.dashboard.PriceUnavailableException;

/** Supplies a price and, when available, whether it is a saved reference value. */
public interface MarketPriceSource {
  /** Returns the latest closing price for {@code ticker}. */
  double getCurrentPrice(String ticker) throws PriceUnavailableException;

  /** Returns the latest price and whether it is a saved reference value. */
  default Price getMarketPrice(String ticker) throws PriceUnavailableException {
    return new Price(getCurrentPrice(ticker), false);
  }

  /** A closing price plus whether it came from saved data. */
  final class Price {
    public final double close;
    public final boolean saved;

    public Price(double close, boolean saved) {
      this.close = close;
      this.saved = saved;
    }
  }
}
