package use_case;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link PortfolioQuoteCurrency}. */
class PortfolioQuoteCurrencyTest {

  @Test
  void usTickersAndNorthAmericanShareClassesAreSameMarket() {
    assertFalse(PortfolioQuoteCurrency.mixesMarkets(Stream.of("AAPL", "MSFT", "SPY", "BND")));
    assertFalse(
        PortfolioQuoteCurrency.mixesMarkets(Stream.of("AAPL", "BRK.A", "BRK.B", "BF.A", "BF.B")));
  }

  @Test
  void canadianAliasesAndSuffixesAreSameMarket() {
    assertFalse(
        PortfolioQuoteCurrency.mixesMarkets(
            Stream.of("XIU", "XIU.TO", "XIU.TRT", "ZAG.TO", "CAD")));
  }

  @Test
  void whitespaceAndCaseAreNormalizedBeforeMarketCheck() {
    assertFalse(PortfolioQuoteCurrency.mixesMarkets(Stream.of(" xiu ", "xiu.to", " XBB.trt ")));
    assertTrue(PortfolioQuoteCurrency.mixesMarkets(Stream.of(" aapl ", " xiu ")));
  }

  @Test
  void mixedUsCanadianOrForeignExchangesAreDetected() {
    assertTrue(PortfolioQuoteCurrency.mixesMarkets(Stream.of("AAPL", "XIU")));
    assertTrue(PortfolioQuoteCurrency.mixesMarkets(Stream.of("AAPL", "XIU.TO")));
    assertTrue(PortfolioQuoteCurrency.mixesMarkets(Stream.of("AAPL", "VOD.L")));
    assertTrue(PortfolioQuoteCurrency.mixesMarkets(Stream.of("XIU.TO", "VOD.L")));
  }

  @Test
  void emptyNullOrSingleTickerStreamsNeverMixMarkets() {
    assertFalse(PortfolioQuoteCurrency.mixesMarkets(null));
    assertFalse(PortfolioQuoteCurrency.mixesMarkets(Stream.empty()));
    assertFalse(PortfolioQuoteCurrency.mixesMarkets(Stream.of("AAPL")));
    assertFalse(PortfolioQuoteCurrency.mixesMarkets(Stream.of("AAPL", null, "   ")));
  }
}
