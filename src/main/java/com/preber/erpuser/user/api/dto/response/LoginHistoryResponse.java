package com.preber.erpuser.user.api.dto.response;

import com.preber.erpuser.user.domain.LoginHistory;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(description = "로그인 기록 (US-02 내 로그인 기록, US-06 사용자 로그인 기록)")
public record LoginHistoryResponse(
        @Schema(description = "로그인 시각")
        Instant loggedInAt,
        @Schema(description = "접속 IP", example = "203.0.113.10", nullable = true)
        String ipAddress,
        @Schema(description = "User-Agent (255자까지)", example = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/131.0", nullable = true)
        String userAgent
) {

    public static LoginHistoryResponse from(LoginHistory loginHistory) {
        return new LoginHistoryResponse(
                loginHistory.getLoggedInAt(),
                loginHistory.getIpAddress(),
                loginHistory.getUserAgent());
    }
}
