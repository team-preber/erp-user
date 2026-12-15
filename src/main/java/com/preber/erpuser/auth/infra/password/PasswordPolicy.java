package com.preber.erpuser.auth.infra.password;

import com.preber.erpuser.auth.exception.UserAuthErrorCode;
import com.preber.erpuser.auth.exception.UserAuthException;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 새 비밀번호 규칙 (AU-04). 어기면 400 PASSWORD_POLICY_VIOLATION
 * - 글자 수: erp.password-policy의 min-length~max-length (기본 8~64)
 * - 영문과 숫자를 각 1자 이상 포함
 * - UTF-8 72바이트 이하. 한글 같은 다바이트 문자는 글자 수가 범위 안이어도 BCrypt 72바이트 제한을 넘을 수 있어 따로 확인
 */
@Component
@RequiredArgsConstructor
@EnableConfigurationProperties(PasswordPolicyProperties.class)
public class PasswordPolicy {

    private final PasswordPolicyProperties properties;

    public void validate(String rawPassword) {
        if (!satisfies(rawPassword)) {
            throw new UserAuthException(UserAuthErrorCode.PASSWORD_POLICY_VIOLATION);
        }
    }

    // BCrypt가 비교할 수 있는 길이인지. 넘으면 어떤 저장된 해시와도 일치할 수 없다.
    public static boolean exceedsBcryptLimit(String rawPassword) {
        return rawPassword.getBytes(StandardCharsets.UTF_8).length > PasswordPolicyProperties.BCRYPT_MAX_BYTES;
    }

    private boolean satisfies(String rawPassword) {
        if (rawPassword == null) {
            return false;
        }
        int length = rawPassword.codePointCount(0, rawPassword.length());
        return length >= properties.minLength()
                && length <= properties.maxLength()
                && !exceedsBcryptLimit(rawPassword)
                && rawPassword.chars().anyMatch(PasswordPolicy::isAsciiLetter)
                && rawPassword.chars().anyMatch(PasswordPolicy::isAsciiDigit);
    }

    private static boolean isAsciiLetter(int ch) {
        return (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z');
    }

    private static boolean isAsciiDigit(int ch) {
        return ch >= '0' && ch <= '9';
    }
}
