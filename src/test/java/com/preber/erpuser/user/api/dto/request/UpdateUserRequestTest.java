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

class UpdateUserRequestTest {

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

    private static Set<String> invalidFields(UpdateUserRequest request) {
        Set<ConstraintViolation<UpdateUserRequest>> violations = validator.validate(request);
        return violations.stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());
    }

    @Test
    @DisplayName("모든 필드를 생략할 수 있다")
    void allowsEmptyRequest() {
        assertThat(invalidFields(new UpdateUserRequest(null, null, null, null))).isEmpty();
    }

    @Test
    @DisplayName("이름, 직책의 앞뒤 공백을 지우고, 공백만 보낸 직책은 빈 문자열(지우기)로 둔다")
    void stripsNameAndPosition() {
        UpdateUserRequest request = new UpdateUserRequest(" 이직원 ", Role.BRANCH_MANAGER, 102L, "   ");

        assertThat(request.name()).isEqualTo("이직원");
        assertThat(request.position()).isEmpty();
        assertThat(invalidFields(request)).isEmpty();
    }

    @Test
    @DisplayName("공백만 보낸 이름은 거부한다")
    void rejectsBlankName() {
        assertThat(invalidFields(new UpdateUserRequest("   ", null, null, null))).containsExactly("name");
    }

    @Test
    @DisplayName("이름 50자, 직책 30자를 넘거나 창고 ID가 양수가 아니면 거부한다")
    void rejectsTooLongOrInvalidValues() {
        UpdateUserRequest request = new UpdateUserRequest("가".repeat(51), null, 0L, "나".repeat(31));

        assertThat(invalidFields(request)).containsExactlyInAnyOrder("name", "warehouseId", "position");
    }
}
