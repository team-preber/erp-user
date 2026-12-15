package com.preber.erpuser.user.api.dto.request;

import static org.assertj.core.api.Assertions.assertThat;

import com.preber.erpuser.user.domain.Role;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CreateUserRequestTest {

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

    private static CreateUserRequest request(String employeeNumber, String name, Role role, Long warehouseId,
                                             String position) {
        return new CreateUserRequest(employeeNumber, name, role, warehouseId, position);
    }

    private static Set<String> invalidFields(CreateUserRequest request) {
        Set<ConstraintViolation<CreateUserRequest>> violations = validator.validate(request);
        return violations.stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());
    }

    @Test
    @DisplayName("사번,이름,직책의 앞뒤 공백을 지우고, 빈 직책은 null로 바꾼다")
    void normalizesFields() {
        CreateUserRequest request = request("  BR002 ", " 박지점 ", Role.BRANCH_STAFF, 102L, "   ");

        assertThat(request.employeeNumber()).isEqualTo("BR002");
        assertThat(request.name()).isEqualTo("박지점");
        assertThat(request.position()).isNull();
        assertThat(invalidFields(request)).isEmpty();
    }

    @ParameterizedTest(name = "사번 \"{0}\"")
    @ValueSource(strings = {"br002", "BR-002", "BR 002", "ABCDEFGHIJ12345678901"})
    @DisplayName("사번이 영문 대문자, 숫자 20자 이하가 아니면 거부한다")
    void rejectsInvalidEmployeeNumber(String employeeNumber) {
        CreateUserRequest request = request(employeeNumber, "박지점", Role.HQ_STAFF, null, null);

        assertThat(invalidFields(request)).containsExactly("employeeNumber");
    }

    @Test
    @DisplayName("필수값(사번,이름,역할)이 없으면 거부한다")
    void rejectsMissingRequiredFields() {
        CreateUserRequest request = request(" ", " ", null, null, null);

        assertThat(invalidFields(request)).containsExactlyInAnyOrder("employeeNumber", "name", "role");
    }

    @Test
    @DisplayName("이름 50자, 직책 30자를 넘거나 창고 ID가 양수가 아니면 거부한다")
    void rejectsTooLongOrInvalidValues() {
        CreateUserRequest request = request("BR002", "가".repeat(51), Role.BRANCH_STAFF, 0L, "나".repeat(31));

        assertThat(invalidFields(request)).containsExactlyInAnyOrder("name", "position", "warehouseId");
    }
}
