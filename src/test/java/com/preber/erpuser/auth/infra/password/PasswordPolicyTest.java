package com.preber.erpuser.auth.infra.password;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.preber.erpuser.auth.exception.UserAuthErrorCode;
import com.preber.erpuser.auth.exception.UserAuthException;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PasswordPolicyTest {

    private final PasswordPolicy defaultPolicy = new PasswordPolicy(new PasswordPolicyProperties(null, null));

    private static void assertViolation(PasswordPolicy policy, String password) {
        Throwable thrown = catchThrowable(() -> policy.validate(password));
        assertThat(thrown).isInstanceOfSatisfying(UserAuthException.class,
                exception -> assertThat(exception.getErrorCode()).isEqualTo(UserAuthErrorCode.PASSWORD_POLICY_VIOLATION));
    }

    @Nested
    @DisplayName("기본 규칙 (8~64자, 영문과 숫자 포함)")
    class DefaultRule {

        @ParameterizedTest(name = "[{0}]")
        @ValueSource(strings = {"Parts2026!", "abcdefg1", "Parts 2026", "비밀번호abc12345"})
        @DisplayName("8자 이상이고 영문과 숫자를 포함하면 통과한다 (공백, 한글 허용)")
        void acceptsValidPassword(String password) {
            assertThatCode(() -> defaultPolicy.validate(password)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("정확히 64자는 통과하고 65자는 거부한다")
        void enforcesMaxLength() {
            assertThatCode(() -> defaultPolicy.validate("a1" + "x".repeat(62))).doesNotThrowAnyException();
            assertViolation(defaultPolicy, "a1" + "x".repeat(63));
        }

        @ParameterizedTest(name = "[{0}]")
        @ValueSource(strings = {"Abc1234", "abcdefgh", "12345678", "비밀번호비밀번호1"})
        @DisplayName("7자 이하이거나 영문 또는 숫자가 없으면 거부한다")
        void rejectsInvalidPassword(String password) {
            assertViolation(defaultPolicy, password);
        }

        @Test
        @DisplayName("글자 수는 64자 안이어도 UTF-8 72바이트를 넘으면 거부한다")
        void rejectsOverBcryptBytes() {
            String password = "a1" + "가".repeat(24); // 26자, 2 + 72 = 74바이트

            assertViolation(defaultPolicy, password);
        }

        @Test
        @DisplayName("null은 거부한다")
        void rejectsNull() {
            assertViolation(defaultPolicy, null);
        }
    }

    @Test
    @DisplayName("설정으로 길이 범위를 바꿀 수 있다")
    void appliesConfiguredLength() {
        PasswordPolicy policy = new PasswordPolicy(new PasswordPolicyProperties(10, 12));

        assertViolation(policy, "abcdefgh1");
        assertThatCode(() -> policy.validate("abcdefghi1")).doesNotThrowAnyException();
        assertViolation(policy, "abcdefghijk12");
    }

    @Test
    @DisplayName("최소가 최대보다 크거나 최대가 72를 넘는 설정은 거부한다")
    void rejectsInvalidProperties() {
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            Validator validator = factory.getValidator();

            assertThat(validator.validate(new PasswordPolicyProperties(8, 64))).isEmpty();
            assertThat(validator.validate(new PasswordPolicyProperties(20, 10))).hasSize(1);
            assertThat(validator.validate(new PasswordPolicyProperties(8, 73))).hasSize(1);
        }
    }
}
