package com.evalora.backend.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class PasswordPolicyTest {

    @Test
    void acceptsAPasswordThatMeetsEveryRule() {
        assertThat(PasswordPolicy.isValid("Employee@2026")).isTrue();
        assertThat(PasswordPolicy.isValid("Abcdefg1!")).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Ab@1",          // shorter than 8
            "12345678@",     // no letter
            "Employee@",     // no number
            "Employee2026",  // no special character
            "        a1"     // whitespace is not a special character
    })
    void rejectsPasswordsThatBreakARule(String password) {
        assertThat(PasswordPolicy.isValid(password)).isFalse();
    }

    @Test
    void acceptsBoundary72Utf8BytePasswordAndRejects73Bytes() {
        String exactly72 = "a".repeat(70) + "1!";
        String seventyThree = "a".repeat(71) + "1!";

        assertThat(PasswordPolicy.isValid(exactly72)).isTrue();
        assertThat(PasswordPolicy.exceedsMaxBytes(exactly72)).isFalse();
        assertThat(PasswordPolicy.violationMessage(exactly72)).isNull();

        assertThat(PasswordPolicy.isValid(seventyThree)).isFalse();
        assertThat(PasswordPolicy.exceedsMaxBytes(seventyThree)).isTrue();
        assertThat(PasswordPolicy.violationMessage(seventyThree))
                .isEqualTo(PasswordPolicy.MAX_LENGTH_MESSAGE);
    }

    @Test
    void measuresUtf8ByteLengthForMultibyteCharacters() {
        // "ab" (2 bytes) + 34 * 'é' (68 bytes) + "1!" (2 bytes) = 72 UTF-8 bytes (38 chars).
        String multibyte72 = "ab" + "é".repeat(34) + "1!";
        // "ab" (2 bytes) + 35 * 'é' (70 bytes) + "1!" (2 bytes) = 74 UTF-8 bytes (39 chars).
        String multibyte74 = "ab" + "é".repeat(35) + "1!";

        assertThat(multibyte72.length()).isEqualTo(38);
        assertThat(PasswordPolicy.isValid(multibyte72)).isTrue();

        assertThat(multibyte74.length()).isEqualTo(39);
        assertThat(PasswordPolicy.exceedsMaxBytes(multibyte74)).isTrue();
        assertThat(PasswordPolicy.isValid(multibyte74)).isFalse();
        assertThat(PasswordPolicy.violationMessage(multibyte74))
                .isEqualTo(PasswordPolicy.MAX_LENGTH_MESSAGE);
    }

    @Test
    void rejectsNull() {
        assertThat(PasswordPolicy.isValid(null)).isFalse();
        assertThat(PasswordPolicy.violationMessage(null)).isEqualTo(PasswordPolicy.MESSAGE);
    }
}
