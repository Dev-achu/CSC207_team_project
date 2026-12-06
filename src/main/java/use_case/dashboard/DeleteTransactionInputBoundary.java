package use_case.dashboard;

/** The "delete a transaction" use case, as the controller sees it. */
public interface DeleteTransactionInputBoundary {

  /**
   * Deletes one transaction and reports the updated dashboard.
   *
   * @param inputData who is deleting and which transaction
   */
  void execute(DeleteTransactionInputData inputData);
}
