package use_case.dashboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import data_access.InMemoryPortfolioRepository;
import entity.AssetClass;
import entity.Portfolio;
import entity.Security;
import entity.Transaction;
import entity.TransactionType;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import use_case.PortfolioDataAccessException;
import use_case.PortfolioRepository;

class DeleteTransactionInteractorTest {
  private static final double DELTA = 1e-9;
  private static final Security APPLE = new Security("AAPL", "Apple Inc.", AssetClass.STOCK);

  private InMemoryPortfolioRepository repository;

  /** Every ticker is priced at $200. */
  private static class FlatPrices implements DashboardStockDataAccessInterface {
    @Override
    public Security findSecurity(String ticker) {
      return APPLE;
    }

    @Override
    public double getCurrentPrice(String ticker) {
      return 200;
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
    Portfolio portfolio = new Portfolio("p1", "ryan", "My Portfolio");
    portfolio.addTransaction(
        new Transaction("buy1", APPLE, TransactionType.BUY, 10, 100, LocalDate.of(2026, 1, 5)));
    portfolio.addTransaction(
        new Transaction("buy2", APPLE, TransactionType.BUY, 5, 160, LocalDate.of(2026, 2, 5)));
    portfolio.addTransaction(
        new Transaction("sell1", APPLE, TransactionType.SELL, 12, 180, LocalDate.of(2026, 3, 5)));
    repository.save(portfolio);
  }

  private RecordingPresenter delete(String username, String id, PortfolioRepository repo) {
    RecordingPresenter presenter = new RecordingPresenter();
    new DeleteTransactionInteractor(repo, new FlatPrices(), presenter)
        .execute(new DeleteTransactionInputData(username, id));
    return presenter;
  }

  @Test
  void deletingASellGivesTheSharesBackAndSaves() {
    RecordingPresenter presenter = delete("ryan", "sell1", repository);

    assertNull(presenter.failMessage);
    assertEquals(15 * 200, presenter.successData.getTotalValue(), DELTA);
    assertEquals(2, presenter.successData.getTransactions().size());
    assertEquals(15, repository.findByOwner("ryan").getQuantityOwned("AAPL"), DELTA);
  }

  @Test
  void aBuyThatALaterSellNeedsCannotBeDeleted() {
    RecordingPresenter presenter = delete("ryan", "buy1", repository);

    assertEquals(
        "Can't delete this buy: your later sells of AAPL need those shares. Delete the sell first.",
        presenter.failMessage);
    assertEquals(3, repository.findByOwner("ryan").getTransactions().size());
  }

  @Test
  void deletingEveryTradeLeavesAnEmptyDashboard() {
    delete("ryan", "sell1", repository);
    delete("ryan", "buy2", repository);
    RecordingPresenter presenter = delete("ryan", "buy1", repository);

    assertNull(presenter.failMessage);
    assertEquals(0, presenter.successData.getTotalValue(), DELTA);
    assertTrue(presenter.successData.getTransactions().isEmpty());
  }

  @Test
  void anUnknownTransactionIsReported() {
    RecordingPresenter presenter = delete("ryan", "nope", repository);

    assertEquals(
        "That transaction no longer exists. Refresh and try again.", presenter.failMessage);
  }

  @Test
  void anotherUsersTransactionCannotBeDeleted() {
    RecordingPresenter presenter = delete("someone-else", "sell1", repository);

    assertEquals(
        "That transaction no longer exists. Refresh and try again.", presenter.failMessage);
    assertEquals(3, repository.findByOwner("ryan").getTransactions().size());
  }

  @Test
  void nobodyLoggedInIsReported() {
    RecordingPresenter presenter = delete(" ", "sell1", repository);

    assertEquals("Please log in to delete transactions.", presenter.failMessage);
  }

  @Test
  void aSaveFailureIsReported() {
    PortfolioRepository failingSave =
        new PortfolioRepository() {
          @Override
          public Portfolio findByOwner(String username) {
            return repository.findByOwner(username);
          }

          @Override
          public void save(Portfolio portfolio) {
            throw new PortfolioDataAccessException("disk full");
          }
        };

    RecordingPresenter presenter = delete("ryan", "sell1", failingSave);

    assertEquals("Could not save your portfolio. Please try again.", presenter.failMessage);
  }
}
