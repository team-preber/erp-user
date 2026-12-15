package com.preber.erpuser.auth.api.cookie;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * refresh 쿠키 설정
 * 이름과 경로는 상수로 고정
 * 프론트와 백엔드 서버가 다른 서버로 배포될 경우 samesite 설정 변경 필요
 */
@Validated
@ConfigurationProperties(prefix = "erp.auth.refresh-cookie")
public record RefreshTokenCookieProperties(
        boolean secure,
        @NotBlank String sameSite
) {
}
