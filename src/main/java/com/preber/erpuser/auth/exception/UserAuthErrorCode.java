package com.preber.erpuser.auth.exception;

import com.preber.erpcommon.web.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum UserAuthErrorCode implements ErrorCode {

    // 401 UNAUTHORIZED
    // 사번이 없거나 비밀번호가 틀려도 같은 코드로 응답해 사번 존재 여부를 확인할 수 없도록 함
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "사번 또는 비밀번호가 올바르지 않습니다."),

    // 401 UNAUTHORIZED
    // refresh 실패(없음, 만료, 폐기, 재사용)모두 이 코드 하나로 통일하여 응답.
    // 재사용 의심은 서버 로그로 기록
    INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN", "로그인이 만료되었습니다. 다시 로그인해주세요.");

    private final HttpStatus status;
    private final String code;
    private final String message;
}
