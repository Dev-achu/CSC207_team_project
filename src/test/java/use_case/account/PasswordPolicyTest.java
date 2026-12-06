package use_case.account;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class PasswordPolicyTest {
  private final PasswordPolicy policy = new PasswordPolicy();

  @Test
  void defaultMinimumLengthIsEight() {
    assertEquals(8, policy.getMinLength());
  }

  @Test
  void strongPasswordIsValid() {
    assertTrue(policy.validate("secret123").isEmpty());
    assertTrue(policy.isValid("secret123"));
  }

  @Test
  void eachRuleHasItsOwnMessage() {
    assertEquals(List.of("Password must not be empty."), policy.validate(null));
    assertEquals(List.of("Password must not be empty."), policy.validate(""));
    assertEquals(List.of("Password must not be only spaces."), policy.validate("        "));
    assertEquals(List.of("Password must be at least 8 characters long."), policy.validate("abc1"));
    assertEquals(
        List.of("Password must contain at least one letter."), policy.validate("12345678"));
    assertEquals(
        List.of("Password must contain at least one number."), policy.validate("abcdefgh"));
  }

  @Test
  void everyBrokenRuleIsReported() {
    assertEquals(
        List.of(
            "Password must be at least 8 characters long.",
            "Password must contain at least one number."),
        policy.validate("abc"));
    assertEquals(
        List.of(
            "Password must be at least 8 characters long.",
            "Password must contain at least one letter."),
        policy.validate("123"));
    assertEquals(
        List.of(
            "Password must be at least 8 characters long.",
            "Password must contain at least one letter.",
            "Password must contain at least one number."),
        policy.validate("!?"));
  }

  @Test
  void customMinimumLengthIsUsed() {
    PasswordPolicy shortPolicy = new PasswordPolicy(4);

    assertTrue(shortPolicy.isValid("ab12"));
    assertEquals(
        List.of("Password must be at least 4 characters long."), shortPolicy.validate("a1"));
  }

  @Test
  void minimumLengthBelowOneIsRejected() {
    assertThrows(IllegalArgumentException.class, () -> new PasswordPolicy(0));
  }
}
