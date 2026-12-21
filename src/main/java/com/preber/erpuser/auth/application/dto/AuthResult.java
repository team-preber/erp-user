package com.preber.erpuser.auth.application.dto;

import com.preber.erpuser.auth.api.dto.response.LoginResponse;
import java.time.Instant;

/**
 * 로그인,재발급 결과
 * response는 응답 바디
 * refreshToken과 refreshTokenExpiresAt은 컨트롤러가 쿠키를 만들 때만 사용
 */
public record AuthResult(
        LoginResponse response,
        String refreshToken,
        Instant refreshTokenExpiresAt
) {

    // 원문 refresh token이 로그에 찍히지 않게 가림
    @Override
    public String toString() {
        return "AuthResult[response=" + response + ", refreshToken=****, refreshTokenExpiresAt=" + refreshTokenExpiresAt + "]";
    }
}
