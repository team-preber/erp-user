package com.preber.erpuser.user.exception;

import com.preber.erpcommon.web.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum UserErrorCode implements ErrorCode {
    // 404 NOT_FOUND
    USER_NOT_FOUND(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "사용자를 찾을 수 없습니다."),
    // 403 FORBIDDEN
    ACCOUNT_INACTIVE(HttpStatus.FORBIDDEN, "ACCOUNT_INACTIVE", "비활성화 된 계정입니다. 관리자에게 문의해주세요"),
    // 400 BAD_REQUEST
    ROLE_TENANCY_MISMATCH(HttpStatus.BAD_REQUEST, "ROLE_TENANCY_MISMATCH", "역할과 소속 창고가 맞지 않습니다."),
    INVALID_TENANCY(HttpStatus.BAD_REQUEST, "INVALID_TENANCY", "소속으로 지정할 수 없는 창고입니다. 활성 지점 창고를 선택해 주세요."),
    // 409 CONFLICT
    DUPLICATE_EMPLOYEE_NUMBER(HttpStatus.CONFLICT, "DUPLICATE_EMPLOYEE_NUMBER", "이미 사용 중인 사번입니다."),
    INVALID_STATUS(HttpStatus.CONFLICT, "INVALID_STATUS", "현재 계정 상태에서는 할 수 없는 작업입니다."),
    CANNOT_DEACTIVATE_SELF(HttpStatus.CONFLICT, "CANNOT_DEACTIVATE_SELF", "자기 자신은 비활성화할 수 없습니다."),
    CANNOT_RESET_SELF(HttpStatus.CONFLICT, "CANNOT_RESET_SELF", "자기 자신의 비밀번호는 초기화할 수 없습니다. 비밀번호 변경을 이용해 주세요."),
    LAST_ADMIN(HttpStatus.CONFLICT, "LAST_ADMIN", "마지막 활성 관리자의 역할은 바꾸거나 비활성화할 수 없습니다."),
    // 503 SERVICE_UNAVAILABLE
    INVENTORY_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "INVENTORY_UNAVAILABLE", "창고 정보를 확인할 수 없습니다. 잠시 후 다시 시도해 주세요.");

    private final HttpStatus status;
    private final String code;
    private final String message;
}
