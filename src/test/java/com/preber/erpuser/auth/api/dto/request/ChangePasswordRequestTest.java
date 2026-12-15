package com.preber.erpuser.auth.api.dto.request;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ChangePasswordRequestTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        factory.close();
    }

    private static Set<String> invalidFields(String currentPassword, String newPassword) {
        Set<ConstraintViolation<ChangePasswordRequest>> violations =
                validator.validate(new ChangePasswordRequest(currentPassword, newPassword));
        return violations.stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());
    }

    @Test
    @DisplayName("규칙 검사는 PasswordPolicy가 하므로, 값만 있으면 통과한다")
    void acceptsAnyNonBlankValues() {
        assertThat(invalidFields("Tmp8xQ2w7Lk3", "short")).isEmpty();
    }

    @Test
    @DisplayName("현재 비밀번호와 새 비밀번호가 비어 있으면 거부한다")
    void rejectsBlank() {
        assertThat(invalidFields(" ", null)).containsExactlyInAnyOrder("currentPassword", "newPassword");
    }

    @Test
    @DisplayName("toString에는 비밀번호를 남기지 않는다")
    void masksPasswordsInToString() {
        assertThat(new ChangePasswordRequest("Tmp8xQ2w7Lk3", "Parts2026!").toString())
                .doesNotContain("Tmp8xQ2w7Lk3", "Parts2026!");
    }
}
