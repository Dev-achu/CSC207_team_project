package use_case.account;

/**
 * Thrown when users cannot be loaded or saved, for example because a file
 * cannot be read or a database is unavailable.
 * It is unchecked so that {@link use_case.UserRepository} methods stay simple,
 * and it lets the account interactors report a storage problem without
 * depending on the exception types of a specific storage library.
 */
public class UserDataAccessException extends RuntimeException {

    /**
     * Creates the exception with a message describing what went wrong.
     *
     * @param message a description of the failure
     */
    public UserDataAccessException(String message) {
        super(message);
    }

    /**
     * Creates the exception with a message and the underlying cause.
     *
     * @param message a description of the failure
     * @param cause   the original exception from the storage layer
     */
    public UserDataAccessException(String message, Throwable cause) {
        super(message, cause);
    }
}
