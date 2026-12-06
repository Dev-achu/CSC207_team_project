package use_case.account;

import java.util.ArrayList;
import java.util.List;

/**
 * The business rules a new password must follow before an account is created. Keeping these rules
 * in their own class gives them a single reason to change (Single Responsibility): the sign-up
 * interactor asks the policy whether a password is acceptable instead of knowing the rules itself.
 *
 * <p>A password is accepted when it is not empty, has at least {@link #DEFAULT_MIN_LENGTH}
 * characters (or the length given to the constructor), and contains at least one letter and one
 * digit.
 */
public class PasswordPolicy {

  /** The minimum password length used by the no-argument constructor. */
  public static final int DEFAULT_MIN_LENGTH = 8;

  private final int minLength;

  /** Creates a policy that requires at least {@link #DEFAULT_MIN_LENGTH} characters. */
  public PasswordPolicy() {
    this(DEFAULT_MIN_LENGTH);
  }

  /**
   * Creates a policy with a custom minimum length.
   *
   * @param minLength the fewest characters a password may have; must be at least 1
   * @throws IllegalArgumentException if minLength is less than 1
   */
  public PasswordPolicy(int minLength) {
    if (minLength < 1) {
      throw new IllegalArgumentException("Minimum password length must be at least 1.");
    }
    this.minLength = minLength;
  }

  public int getMinLength() {
    return minLength;
  }

  /**
   * Checks a password against every rule of this policy, so the user can fix all problems at once.
   * An empty password, or one made only of spaces, reports just that single problem because the
   * other rules add nothing useful in that case.
   *
   * @param password the plain-text password the user typed
   * @return the messages for every rule the password breaks, in a fixed order; empty if the
   *     password is acceptable
   */
  public List<String> validate(String password) {
    List<String> problems = new ArrayList<>();
    if (password == null || password.isEmpty()) {
      problems.add("Password must not be empty.");
      return problems;
    }
    if (password.isBlank()) {
      problems.add("Password must not be only spaces.");
      return problems;
    }
    if (password.length() < minLength) {
      problems.add("Password must be at least " + minLength + " characters long.");
    }
    if (!containsLetter(password)) {
      problems.add("Password must contain at least one letter.");
    }
    if (!containsDigit(password)) {
      problems.add("Password must contain at least one number.");
    }
    return problems;
  }

  /**
   * Returns whether a password follows this policy.
   *
   * @param password the plain-text password the user typed
   * @return true if {@link #validate(String)} finds no problem
   */
  public boolean isValid(String password) {
    return validate(password).isEmpty();
  }

  private static boolean containsLetter(String text) {
    for (int i = 0; i < text.length(); i++) {
      if (Character.isLetter(text.charAt(i))) {
        return true;
      }
    }
    return false;
  }

  private static boolean containsDigit(String text) {
    for (int i = 0; i < text.length(); i++) {
      if (Character.isDigit(text.charAt(i))) {
        return true;
      }
    }
    return false;
  }
}
