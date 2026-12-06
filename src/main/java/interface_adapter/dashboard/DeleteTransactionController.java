package interface_adapter.dashboard;

import use_case.dashboard.DeleteTransactionInputBoundary;
import use_case.dashboard.DeleteTransactionInputData;

/** Turns a "delete this transaction" click into input data for the use case. */
public class DeleteTransactionController {
  private final DeleteTransactionInputBoundary deleteTransactionInteractor;

  /**
   * Creates the controller.
   *
   * @param deleteTransactionInteractor the use case to run
   */
  public DeleteTransactionController(DeleteTransactionInputBoundary deleteTransactionInteractor) {
    this.deleteTransactionInteractor = deleteTransactionInteractor;
  }

  /**
   * Deletes one of the user's transactions.
   *
   * @param username the logged-in user's username
   * @param transactionId the id of the transaction to delete
   */
  public void execute(String username, String transactionId) {
    deleteTransactionInteractor.execute(new DeleteTransactionInputData(username, transactionId));
  }
}
