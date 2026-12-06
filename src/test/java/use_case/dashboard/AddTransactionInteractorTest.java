package use_case.dashboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import data_access.InMemoryPortfolioRepository;
import entity.AssetClass;
import entity.Portfolio;
import entity.Security;
import entity.TransactionType;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AddTransactionInteractorTest {
  private static final double DELTA = 1e-9;
  private static final LocalDate DATE = LocalDate.of(2026, 11, 20);

  private InMemoryPortfolioRepository repository;
  private StubStockData stockData;

  /** A fake market data source so tests never touch a real API. */
  private static class StubStockData implements DashboardStockDataAccessInterface {
    private final Map<String, Security> securities = new HashMap<>();
    private final Map<String, Double> prices = new HashMap<>();
    private final Set<String> failingTickers = new HashSet<>();
    private String lookupFailure;

    void add(Security security, double price) {
      securities.put(security.getTicker(), security);
      prices.put(security.getTicker(), price);
    }

    @Override
    public Security findSecurity(String ticker) throws PriceUnavailableException {
      if (lookupFailure != null) {
        throw new PriceUnavailableException(lookupFailure);
      }
      return securities.get(ticker);
    }

    @Override
    public double getCurrentPrice(String ticker) throws PriceUnavailableException {
      if (failingTickers.contains(ticker)) {
        throw new PriceUnavailableException("API down");
      }
      return prices.get(ticker);
    }
  }

  /** Remembers what the interactor sent, so tests can check it. */
  private static class RecordingPresenter implements AddTransactionOutputBoundary {
    AddTransactionOutputData successData;
    String failMessage;

    @Override
    public void prepareSuccessView(AddTransactionOutputData outputData) {
      successData = outputData;
    }

    @Override
    public void prepareFailView(String errorMessage) {
      failMessage = errorMessage;
    }
  }

  @BeforeEach
  void setUp() {
    repository = new InMemoryPortfolioRepository();
    stockData = new StubStockData();
    stockData.add(new Security("AAPL", "Apple Inc.", AssetClass.STOCK), 150);
    stockData.add(new Security("BND", "Vanguard Total Bond Market ETF", AssetClass.BOND), 50);
  }

  private RecordingPresenter run(
      String ticker, TransactionType type, double quantity, double price) {
    RecordingPresenter presenter = new RecordingPresenter();
    AddTransactionInteractor interactor =
        new AddTransactionInteractor(repository, stockData, presenter);
    interactor.execute(new AddTransactionInputData("ryan", ticker, type, quantity, price, DATE));
    return presenter;
  }

  @Test
  void firstBuyCreatesPortfolioAndReportsValue() {
    RecordingPresenter presenter = run("AAPL", TransactionType.BUY, 10, 100);

    assertNull(presenter.failMessage);
    assertEquals(1500, presenter.successData.getTotalValue(), DELTA);
    assertEquals(1.0, presenter.successData.getAllocation().get("STOCK"), DELTA);
    assertEquals(1, presenter.successData.getHoldings().size());
    assertNotNull(repository.findByOwner("ryan"));
  }

  @Test
  void allocationIsSplitByAssetClass() {
    run("AAPL", TransactionType.BUY, 10, 100);
    RecordingPresenter presenter = run("BND", TransactionType.BUY, 20, 50);

    assertEquals(2500, presenter.successData.getTotalValue(), DELTA);
    assertEquals(0.6, presenter.successData.getAllocation().get("STOCK"), DELTA);
    assertEquals(0.4, presenter.successData.getAllocation().get("BOND"), DELTA);
  }

  @Test
  void lowercaseTickerIsAccepted() {
    RecordingPresenter presenter = run("aapl", TransactionType.BUY, 1, 100);

    assertNull(presenter.failMessage);
    assertEquals("AAPL", presenter.successData.getHoldings().get(0).getTicker());
  }

  @Test
  void unknownTickerFails() {
    RecordingPresenter presenter = run("ZZZZ", TransactionType.BUY, 1, 10);

    assertNull(presenter.successData);
    assertEquals("Unknown ticker: ZZZZ", presenter.failMessage);
    assertNull(repository.findByOwner("ryan"));
  }

  @Test
  void lookupFailureShowsTheRealReasonInsteadOfUnknownTicker() {
    stockData.lookupFailure = "Alpha Vantage's daily request limit was reached.";

    RecordingPresenter presenter = run("ZAG.TRT", TransactionType.BUY, 5, 200);

    assertNull(presenter.successData);
    assertEquals(
        "Could not check ZAG.TRT right now. Alpha Vantage's daily request limit was reached.",
        presenter.failMessage);
    assertNull(repository.findByOwner("ryan"));
  }

  @Test
  void sellingMoreThanOwnedFailsAndChangesNothing() {
    run("AAPL", TransactionType.BUY, 5, 100);
    RecordingPresenter presenter = run("AAPL", TransactionType.SELL, 6, 100);

    assertNull(presenter.successData);
    assertTrue(presenter.failMessage.startsWith("Cannot sell"));
    Portfolio saved = repository.findByOwner("ryan");
    assertEquals(5, saved.getQuantityOwned("AAPL"), DELTA);
  }

  @Test
  void negativeQuantityFails() {
    RecordingPresenter presenter = run("AAPL", TransactionType.BUY, -1, 100);

    assertEquals("Quantity must be greater than 0.", presenter.failMessage);
  }

  @Test
  void negativePriceFails() {
    RecordingPresenter presenter = run("AAPL", TransactionType.BUY, 1, -100);

    assertEquals("Price must be greater than 0.", presenter.failMessage);
  }

  @Test
  void missingDateFails() {
    RecordingPresenter presenter = new RecordingPresenter();
    new AddTransactionInteractor(repository, stockData, presenter)
        .execute(new AddTransactionInputData("ryan", "AAPL", TransactionType.BUY, 1, 100, null));

    assertEquals("Please enter a trade date.", presenter.failMessage);
  }

  @Test
  void priceFetchFailureFallsBackToLastKnownPrice() {
    stockData.failingTickers.add("AAPL");
    RecordingPresenter presenter = run("AAPL", TransactionType.BUY, 10, 120);

    if (presenter.successData == null) {
      fail("Expected success, got: " + presenter.failMessage);
    }
    assertEquals(1200, presenter.successData.getTotalValue(), DELTA);
    assertEquals(1, presenter.successData.getStalePriceTickers().size());
    assertEquals("AAPL", presenter.successData.getStalePriceTickers().get(0));
  }

<<<<<<< HEAD
  private RecordingPresenter runOn(
      String ticker, TransactionType type, double quantity, LocalDate date) {
    RecordingPresenter presenter = new RecordingPresenter();
    Clock today = Clock.fixed(DATE.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
    new AddTransactionInteractor(repository, stockData, presenter, today)
        .execute(new AddTransactionInputData("ryan", ticker, type, quantity, 100, date));
=======
  // ---- choosing the asset class: cash and commodities ----

  private RecordingPresenter runAs(
      String assetClass, String ticker, TransactionType type, double quantity, double price) {
    RecordingPresenter presenter = new RecordingPresenter();
    new AddTransactionInteractor(repository, stockData, presenter)
        .execute(
            new AddTransactionInputData("ryan", ticker, type, quantity, price, DATE, assetClass));
>>>>>>> main
    return presenter;
  }

  @Test
<<<<<<< HEAD
  void aTradeDatedInTheFutureFails() {
    RecordingPresenter presenter = runOn("AAPL", TransactionType.BUY, 1, DATE.plusDays(1));

    assertEquals("Trade date can't be in the future.", presenter.failMessage);
    assertNull(repository.findByOwner("ryan"));
  }

  @Test
  void aTradeDatedTodayIsAccepted() {
    RecordingPresenter presenter = runOn("AAPL", TransactionType.BUY, 1, DATE);

    assertNull(presenter.failMessage);
  }

  @Test
  void sellingBeforeTheBuyDateFails() {
    runOn("AAPL", TransactionType.BUY, 5, DATE);

    RecordingPresenter presenter = runOn("AAPL", TransactionType.SELL, 2, LocalDate.of(2020, 1, 1));

    assertEquals(
        "Cannot sell 2 AAPL on 2020-01-01: you only owned 0 on that date.", presenter.failMessage);
    assertEquals(5, repository.findByOwner("ryan").getQuantityOwned("AAPL"), DELTA);
  }

  @Test
  void aBackDatedSellCannotUseSharesALaterSellNeeds() {
    runOn("AAPL", TransactionType.BUY, 10, LocalDate.of(2026, 1, 1));
    runOn("AAPL", TransactionType.SELL, 8, LocalDate.of(2026, 6, 1));

    RecordingPresenter presenter = runOn("AAPL", TransactionType.SELL, 5, LocalDate.of(2026, 3, 1));

    assertEquals(
        "Cannot sell 5 AAPL on 2026-03-01: your later sells already use those shares "
            + "(you can sell at most 2 on that date).",
=======
  void depositingCashNeedsNoTickerLookupAndIsWorthOneDollarPerUnit() {
    // The stub knows no "CASH" ticker and has no price for it: cash must not need either.
    RecordingPresenter presenter = runAs("CASH", "", TransactionType.BUY, 500, 0);

    assertNull(presenter.failMessage);
    assertEquals(500, presenter.successData.getTotalValue(), DELTA);
    assertEquals(1.0, presenter.successData.getAllocation().get("CASH"), DELTA);
    HoldingSummary cash = presenter.successData.getHoldings().get(0);
    assertEquals("CASH", cash.getTicker());
    assertEquals("CASH", cash.getAssetClass());
    assertEquals(1.0, cash.getPrice(), DELTA);
    assertTrue(presenter.successData.getStalePriceTickers().isEmpty());
  }

  @Test
  void cashSitsBesideOtherHoldingsInTheAllocation() {
    run("AAPL", TransactionType.BUY, 10, 150); // $1,500 of stock
    RecordingPresenter presenter = runAs("CASH", "CASH", TransactionType.BUY, 500, 1);

    assertEquals(2000, presenter.successData.getTotalValue(), DELTA);
    assertEquals(0.25, presenter.successData.getAllocation().get("CASH"), DELTA);
  }

  @Test
  void withdrawingCashLowersTheBalance() {
    runAs("CASH", "", TransactionType.BUY, 500, 1);

    RecordingPresenter presenter = runAs("CASH", "", TransactionType.SELL, 200, 1);

    assertEquals(300, presenter.successData.getTotalValue(), DELTA);
  }

  @Test
  void withdrawingMoreCashThanHeldFails() {
    runAs("CASH", "", TransactionType.BUY, 100, 1);

    RecordingPresenter presenter = runAs("CASH", "", TransactionType.SELL, 250, 1);

    assertEquals("Cannot withdraw $250.00: you only have $100.00 in cash.", presenter.failMessage);
  }

  @Test
  void cashAmountMustBePositive() {
    RecordingPresenter presenter = runAs("CASH", "", TransactionType.BUY, 0, 1);

    assertEquals("Amount must be greater than 0.", presenter.failMessage);
  }

  @Test
  void chosenAssetClassOverridesTheDetectedOne() {
    stockData.add(new Security("PHYS", "Sprott Physical Gold Trust", AssetClass.STOCK), 20);

    RecordingPresenter presenter = runAs("COMMODITY", "PHYS", TransactionType.BUY, 10, 20);

    assertEquals("COMMODITY", presenter.successData.getHoldings().get(0).getAssetClass());
    assertEquals(1.0, presenter.successData.getAllocation().get("COMMODITY"), DELTA);
  }

  @Test
  void unknownAssetClassFails() {
    RecordingPresenter presenter = runAs("CRYPTO", "AAPL", TransactionType.BUY, 1, 100);

    assertEquals(
        "Unknown asset class: CRYPTO. Use one of STOCK, BOND, COMMODITY, CASH.",
>>>>>>> main
        presenter.failMessage);
  }

  @Test
<<<<<<< HEAD
  void aMissingTickerIsReportedFirst() {
    RecordingPresenter presenter = run("  ", TransactionType.BUY, 1, 100);

    assertEquals("Please enter a ticker, like AAPL.", presenter.failMessage);
  }

  @Test
  void tinyQuantitiesAreNotShownInScientificNotation() {
    assertEquals("0.0000001", AddTransactionInteractor.formatQuantity(0.0000001));
    assertEquals("3.0000001", AddTransactionInteractor.formatQuantity(3.0000001000000003));
    assertEquals("10", AddTransactionInteractor.formatQuantity(10.0));
  }

  @Test
  void theHistoryListsTradesNewestFirst() {
    runOn("AAPL", TransactionType.BUY, 10, LocalDate.of(2026, 1, 1));
    RecordingPresenter presenter = runOn("BND", TransactionType.BUY, 5, LocalDate.of(2026, 2, 1));

    assertEquals(2, presenter.successData.getTransactions().size());
    assertEquals("BND", presenter.successData.getTransactions().get(0).getTicker());
    assertEquals(500, presenter.successData.getTransactions().get(0).getTotal(), DELTA);
    assertEquals("AAPL", presenter.successData.getTransactions().get(1).getTicker());
=======
  void cashCanBeAddedToACanadianPortfolio() {
    stockData.add(new Security("XIU.TO", "iShares S&P/TSX 60", AssetClass.STOCK), 38);
    run("XIU.TO", TransactionType.BUY, 10, 38);

    RecordingPresenter presenter = runAs("CASH", "", TransactionType.BUY, 100, 1);

    assertNull(presenter.failMessage);
    assertEquals(480, presenter.successData.getTotalValue(), DELTA);
>>>>>>> main
  }
}
