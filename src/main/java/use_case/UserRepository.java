package use_case;

import entity.User;

/**
 * Data access interface for loading and saving users. It lives in the use case layer so that the
 * account interactors depend on this interface, not on a concrete database or file class
 * (Dependency Inversion). Used by the account use cases (sign up, log in, log out). Implementations
 * should throw {@link use_case.account.UserDataAccessException} when the underlying storage cannot
 * be read or written.
 */
public interface UserRepository {

  /**
   * Checks whether a user with the given username already exists. Usernames are compared after
   * removing leading and trailing spaces, the same way {@link User} stores them, and without regard
   * to letter case, so "Haroun" and "haroun" are the same username.
   *
   * @param username the username to look for
   * @return true if a user with this username exists, false otherwise
   */
  boolean existsByUsername(String username);

  /**
   * Returns the user with the given username. Like {@link #existsByUsername(String)}, the match
   * ignores leading and trailing spaces and letter case.
   *
   * @param username the username to look for
   * @return the matching user, or null if there is no such user
   */
  User findByUsername(String username);

  /**
   * Returns the user with the given id.
   *
   * @param id the user's unique id
   * @return the matching user, or null if there is no such user
   */
  User findById(String id);

  /**
   * Saves a user, replacing any earlier version with the same id.
   *
   * @param user the user to save
   */
  void save(User user);
}
