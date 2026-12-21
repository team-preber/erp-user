package com.preber.erpuser.auth.infra.password;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 새 비밀번호 길이 규칙 (erp.password-policy). 값을 바꾸면 재배포 없이 설정만으로 규칙이 바뀐다.
 * 생략하면 명세 v1.2 기준 8~64자
 *
 * @param minLength 최소 글자 수
 * @param maxLength 최대 글자 수. BCrypt는 72바이트까지만 비교하므로 72를 넘길 수 없다
 */
@Validated
@ConfigurationProperties(prefix = "erp.password-policy")
public record PasswordPolicyProperties(
        @Positive Integer minLength,
        @Positive Integer maxLength
) {

    static final int DEFAULT_MIN_LENGTH = 8;
    static final int DEFAULT_MAX_LENGTH = 64;
    static final int BCRYPT_MAX_BYTES = 72;

    public PasswordPolicyProperties {
        minLength = minLength == null ? DEFAULT_MIN_LENGTH : minLength;
        maxLength = maxLength == null ? DEFAULT_MAX_LENGTH : maxLength;
    }

    @AssertTrue(message = "min-length는 max-length 이하여야 합니다.")
    public boolean isLengthRangeValid() {
        return minLength <= maxLength;
    }

    @AssertTrue(message = "max-length는 BCrypt 제한인 72 이하여야 합니다.")
    public boolean isMaxLengthWithinBcryptLimit() {
        return maxLength <= BCRYPT_MAX_BYTES;
    }
}
