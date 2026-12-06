package use_case.dashboard;

/** What the user asked to delete: one transaction from their own portfolio. */
public class DeleteTransactionInputData {
  private final String username;
  private final String transactionId;

  /**
   * Creates the input data.
   *
   * @param username the logged-in user's username
   * @param transactionId the id of the transaction to delete
   */
  public DeleteTransactionInputData(String username, String transactionId) {
    this.username = username;
    this.transactionId = transactionId;
  }

  public String getUsername() {
    return username;
  }

  public String getTransactionId() {
    return transactionId;
  }
}
