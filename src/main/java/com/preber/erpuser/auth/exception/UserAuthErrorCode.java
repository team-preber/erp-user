package com.preber.erpuser.auth.exception;

import com.preber.erpcommon.web.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum UserAuthErrorCode implements ErrorCode {

    // 400 BAD_REQUEST
    INVALID_CURRENT_PASSWORD(HttpStatus.BAD_REQUEST, "INVALID_CURRENT_PASSWORD", "현재 비밀번호가 올바르지 않습니다."),
    PASSWORD_POLICY_VIOLATION(HttpStatus.BAD_REQUEST, "PASSWORD_POLICY_VIOLATION", "새 비밀번호가 규칙에 맞지 않습니다. 영문과 숫자를 각 1자 이상 포함해 8~64자로 입력해 주세요."),
    PASSWORD_SAME_AS_CURRENT(HttpStatus.BAD_REQUEST, "PASSWORD_SAME_AS_CURRENT", "새 비밀번호는 현재 비밀번호와 달라야 합니다."),

    // 403 FORBIDDEN
    // 비밀번호 변경이 필요한 토큰(pwdChangeRequired=true)은 비밀번호 변경, 내 정보, 로그아웃만 허용
    PASSWORD_CHANGE_REQUIRED(HttpStatus.FORBIDDEN, "PASSWORD_CHANGE_REQUIRED", "비밀번호를 변경한 뒤 이용할 수 있습니다."),

    // 401 UNAUTHORIZED
    // 사번이 없거나 비밀번호가 틀려도 같은 코드로 응답해 사번 존재 여부를 확인할 수 없도록 함
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "사번 또는 비밀번호가 올바르지 않습니다."),

    // 401 UNAUTHORIZED
    // 사번, 비밀번호는 맞지만 로그인 화면에서 고른 소속(관리자, 본사, 지점)이 계정 역할과 다름
    AFFILIATION_MISMATCH(HttpStatus.UNAUTHORIZED, "AFFILIATION_MISMATCH", "선택한 소속과 계정의 소속이 다릅니다."),

    // 401 UNAUTHORIZED
    // refresh 실패(없음, 만료, 폐기, 재사용)모두 이 코드 하나로 통일하여 응답.
    // 재사용 의심은 서버 로그로 기록
    INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN", "로그인이 만료되었습니다. 다시 로그인해주세요."),

    // 503 SERVICE_UNAVAILABLE
    // 로그인이 몰려 비밀번호 비교 차례를 기다리다 제한 시간을 넘김
    LOGIN_BUSY(HttpStatus.SERVICE_UNAVAILABLE, "LOGIN_BUSY", "로그인 요청이 많습니다. 잠시 후 다시 시도해 주세요.");

    private final HttpStatus status;
    private final String code;
    private final String message;
}
