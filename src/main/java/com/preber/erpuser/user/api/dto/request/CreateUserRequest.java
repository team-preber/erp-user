package com.preber.erpuser.user.api.dto.request;

import com.preber.erpuser.user.domain.Role;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

@Schema(description = "사용자 등록 요청")
public record CreateUserRequest(
        @Schema(description = "사번. 영문 대문자와 숫자, 최대 20자. 등록 후 변경 불가", example = "BR002")
        @NotBlank(message = "사번을 입력해 주세요.")
        @Size(max = 20, message = "사번은 20자 이하여야 합니다.")
        @Pattern(regexp = "^[A-Z0-9]+$", message = "사번은 영문 대문자와 숫자만 사용할 수 있습니다.")
        String employeeNumber,

        @Schema(description = "이름 (최대 50자)", example = "박지점")
        @NotBlank(message = "이름을 입력해 주세요.")
        @Size(max = 50, message = "이름은 50자 이하여야 합니다.")
        String name,

        @Schema(description = "역할. 소속 유형은 역할로 정해진다", example = "BRANCH_STAFF")
        @NotNull(message = "역할을 선택해 주세요.")
        Role role,

        @Schema(description = "소속 지점 창고 ID. 지점 역할은 필수, 본사 역할은 null", example = "102", nullable = true)
        @Positive(message = "창고 ID가 올바르지 않습니다.")
        Long warehouseId,

        @Schema(description = "직책 (최대 30자)", example = "사원", nullable = true)
        @Size(max = 30, message = "직책은 30자 이하여야 합니다.")
        String position
) {

    // 사번, 이름, 직책의 앞뒤 공백을 지우고, 빈 직책은 null로 저장
    public CreateUserRequest {
        employeeNumber = employeeNumber == null ? null : employeeNumber.strip();
        name = name == null ? null : name.strip();
        position = position == null || position.isBlank() ? null : position.strip();
    }
}
