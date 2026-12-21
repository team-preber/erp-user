package com.preber.erpuser.auth.api.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/**
 * 비밀번호 변경 요청 (AU-04)
 * 여기서는 값이 있는지만 확인한다. 새 비밀번호 규칙은 PasswordPolicy가 확인해 400 PASSWORD_POLICY_VIOLATION으로 응답한다.
 */
@Schema(description = "비밀번호 변경 요청")
public record ChangePasswordRequest(
        @Schema(description = "현재 비밀번호 (임시 비밀번호 포함)", example = "Tmp8xQ2w7Lk3")
        @NotBlank(message = "현재 비밀번호를 입력해 주세요.")
        String currentPassword,

        @Schema(description = "새 비밀번호. 8~64자, 영문과 숫자를 각 1자 이상 포함, 현재 비밀번호와 달라야 함", example = "Parts2026!")
        @NotBlank(message = "새 비밀번호를 입력해 주세요.")
        String newPassword
) {

    // record 기본 toString은 모든 필드를 출력하므로, 로그에 찍혀도 비밀번호가 남지 않게 가림
    @Override
    public String toString() {
        return "ChangePasswordRequest[currentPassword=****, newPassword=****]";
    }
}
