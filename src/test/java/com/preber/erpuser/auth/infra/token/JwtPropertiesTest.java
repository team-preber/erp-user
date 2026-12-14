package com.preber.erpuser.auth.infra.token;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.time.Duration;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;

class JwtPropertiesTest {

    private static final Resource TEST_PRIVATE_KEY = new ClassPathResource("erp-security-test/test-private.pem");
    private static final Resource TEST_PUBLIC_KEY = new ClassPathResource("erp-security-test/test-public.pem");

    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
    private static final Validator VALIDATOR = FACTORY.getValidator();

    @AfterAll
    static void close() {
        FACTORY.close();
    }

    private static JwtProperties properties(Duration accessTtl, Duration refreshTtl, Duration reuseGrace) {
        return new JwtProperties("erp-auth", "erp-api", "test-key", TEST_PRIVATE_KEY, TEST_PUBLIC_KEY,
                accessTtl, refreshTtl, reuseGrace);
    }

    private static Set<String> violatedProperties(JwtProperties properties) {
        Set<ConstraintViolation<JwtProperties>> violations = VALIDATOR.validate(properties);
        return violations.stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());
    }

    @Test
    @DisplayName("기본 설정값(5분, 7일, 10초)은 통과한다")
    void acceptsDefaultValues() {
        JwtProperties properties = properties(Duration.ofMinutes(5), Duration.ofDays(7), Duration.ofSeconds(10));

        assertThat(violatedProperties(properties)).isEmpty();
    }

    @ParameterizedTest(name = "{0}초")
    @ValueSource(longs = {0, -1})
    @DisplayName("access token 유효시간이 0 이하이면 거부한다")
    void rejectsNonPositiveAccessTokenTtl(long seconds) {
        JwtProperties properties = properties(Duration.ofSeconds(seconds), Duration.ofDays(7), Duration.ofSeconds(10));

        assertThat(violatedProperties(properties)).containsExactly("accessTokenTtlPositive");
    }

    @ParameterizedTest(name = "{0}초")
    @ValueSource(longs = {0, -1})
    @DisplayName("refresh token 유효기간이 0 이하이면 거부한다")
    void rejectsNonPositiveRefreshTokenTtl(long seconds) {
        JwtProperties properties = properties(Duration.ofMinutes(5), Duration.ofSeconds(seconds), Duration.ofSeconds(10));

        assertThat(violatedProperties(properties)).containsExactly("refreshTokenTtlPositive");
    }

    @ParameterizedTest(name = "{0}초")
    @ValueSource(longs = {0, -1})
    @DisplayName("refresh token 재사용 유예가 0 이하이면 거부한다")
    void rejectsNonPositiveReuseGrace(long seconds) {
        JwtProperties properties = properties(Duration.ofMinutes(5), Duration.ofDays(7), Duration.ofSeconds(seconds));

        assertThat(violatedProperties(properties)).containsExactly("refreshReuseGracePositive");
    }

    @Test
    @DisplayName("값이 없으면 @NotNull 위반만 나고 양수 검사는 중복으로 걸리지 않는다")
    void reportsOnlyNotNullWhenMissing() {
        JwtProperties properties = properties(null, Duration.ofDays(7), Duration.ofSeconds(10));

        assertThat(violatedProperties(properties)).containsExactly("accessTokenTtl");
    }
}
