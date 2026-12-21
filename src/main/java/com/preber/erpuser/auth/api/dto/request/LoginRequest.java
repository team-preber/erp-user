package com.preber.erpuser.auth.api.dto.request;

import com.preber.erpuser.auth.domain.LoginAffiliation;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "로그인 요청")
public record LoginRequest(
        @Schema(description = "사번 (앞뒤 공백 제거 후 최대 20자)", example = "BR001")
        @NotBlank(message = "사번을 입력해 주세요.")
        @Size(max = 20, message = "사번은 20자 이하여야 합니다.")
        String employeeNumber,

        @Schema(description = "비밀번호", example = "Parts2026!")
        @NotBlank(message = "비밀번호를 입력해 주세요.")
        String password,

        @Schema(description = "로그인 화면에서 고른 소속 (ADMIN 관리자, HQ 본사, BRANCH 지점)", example = "BRANCH")
        @NotNull(message = "소속을 선택해 주세요.")
        LoginAffiliation affiliation
) {

    // 사번만 앞뒤 공백을 지움
    // 비밀번호의 공백은 비밀번호의 일부이므로 그대로
    public LoginRequest {
        employeeNumber = employeeNumber == null ? null : employeeNumber.strip();
    }

    // record 기본 toString은 모든 필드를 출력하므로, 로그에 찍혀도 비밀번호가 남지 않게 가림
    @Override
    public String toString() {
        return "LoginRequest[employeeNumber=" + employeeNumber + ", password=****, affiliation=" + affiliation + "]";
    }
}
