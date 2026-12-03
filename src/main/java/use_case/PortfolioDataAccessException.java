package use_case;

/**
 * Thrown by a {@link PortfolioRepository} when portfolios cannot be read or saved, for example
 * because the save file is missing permissions or is corrupted. Interactors catch it and show the
 * user an error instead of crashing.
 */
public class PortfolioDataAccessException extends RuntimeException {

  /** Creates a new {@code PortfolioDataAccessException}. */
  public PortfolioDataAccessException(String message) {
    super(message);
  }

  /**
   * Creates the exception with a message and the underlying cause.
   *
   * @param message a description of the failure
   * @param cause the original exception from the storage layer
   */
  public PortfolioDataAccessException(String message, Throwable cause) {
    super(message, cause);
  }
}
