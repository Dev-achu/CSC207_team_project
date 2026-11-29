package use_case.account;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordPolicyTest {
    private final PasswordPolicy policy = new PasswordPolicy();

    @Test
    void defaultMinimumLengthIsEight() {
        assertEquals(8, policy.getMinLength());
    }

    @Test
    void strongPasswordIsValid() {
        assertNull(policy.validate("secret123"));
        assertTrue(policy.isValid("secret123"));
    }

    @Test
    void eachRuleHasItsOwnMessage() {
        assertEquals("Password must not be empty.", policy.validate(null));
        assertEquals("Password must not be empty.", policy.validate(""));
        assertEquals("Password must not be only spaces.", policy.validate("        "));
        assertEquals("Password must be at least 8 characters long.", policy.validate("abc1"));
        assertEquals("Password must contain at least one letter.", policy.validate("12345678"));
        assertEquals("Password must contain at least one number.", policy.validate("abcdefgh"));
    }

    @Test
    void customMinimumLengthIsUsed() {
        PasswordPolicy shortPolicy = new PasswordPolicy(4);

        assertTrue(shortPolicy.isValid("ab12"));
        assertEquals("Password must be at least 4 characters long.", shortPolicy.validate("a1"));
    }

    @Test
    void minimumLengthBelowOneIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new PasswordPolicy(0));
    }
}
