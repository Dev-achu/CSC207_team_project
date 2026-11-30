package use_case;

/**
 * Thrown when portfolios cannot be loaded or saved, for example because a
 * database is unavailable or contains invalid data.
 * It is unchecked so that {@link PortfolioRepository} methods stay simple,
 * and it lets interactors report a storage problem without depending on the
 * exception types of a specific database or storage library.
 */
public class PortfolioDataAccessException extends RuntimeException {

    /**
     * Creates the exception with a message describing what went wrong.
     *
     * @param message a description of the failure
     */
    public PortfolioDataAccessException(String message) {
        super(message);
    }

    /**
     * Creates the exception with a message and the underlying cause.
     *
     * @param message a description of the failure
     * @param cause   the original exception from the storage layer
     */
    public PortfolioDataAccessException(String message, Throwable cause) {
        super(message, cause);
    }
}
