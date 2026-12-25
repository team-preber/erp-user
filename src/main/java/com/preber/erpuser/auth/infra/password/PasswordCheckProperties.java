package com.preber.erpuser.auth.infra.password;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * 로그인 비밀번호 비교의 동시 실행 제한 (erp.password-check)
 *
 * @param maxConcurrent 동시에 비교할 수 있는 요청 수. BCrypt는 CPU만 쓰므로 CPU 수보다 많이 키워도 처리량이 늘지 않는다
 * @param waitTimeout   차례를 기다리는 최대 시간. Gateway 응답 제한(10초)보다 짧아야 한다
 */
@Validated
@ConfigurationProperties(prefix = "erp.password-check")
public record PasswordCheckProperties(
        @DefaultValue("4") @Positive int maxConcurrent,
        @DefaultValue("3s") @NotNull Duration waitTimeout
) {
}
