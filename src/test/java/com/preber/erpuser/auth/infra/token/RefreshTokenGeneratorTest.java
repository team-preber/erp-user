package com.preber.erpuser.auth.infra.token;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RefreshTokenGeneratorTest {

    private final RefreshTokenGenerator refreshTokenGenerator = new RefreshTokenGenerator();

    @Test
    @DisplayName("URL-safe 문자로 된 43자 원문을 만든다")
    void generatesUrlSafeToken() {
        String rawToken = refreshTokenGenerator.generate();

        assertThat(rawToken).matches("[A-Za-z0-9_-]{43}");
    }

    @Test
    @DisplayName("만들 때마다 다른 값이 나온다")
    void generatesDifferentTokens() {
        Set<String> tokens = new HashSet<>();
        for (int i = 0; i < 100; i++) {
            tokens.add(refreshTokenGenerator.generate());
        }

        assertThat(tokens).hasSize(100);
    }

    @Test
    @DisplayName("SHA-256 hex 소문자 64자로 해시한다")
    void hashesWithSha256Hex() {
        // "abc"의 SHA-256 값(FIPS 180-2 표준 테스트 벡터)
        String expected = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

        assertThat(refreshTokenGenerator.hash("abc")).isEqualTo(expected);
    }

    @Test
    @DisplayName("같은 원문은 항상 같은 해시가 나온다")
    void hashIsDeterministic() {
        String rawToken = refreshTokenGenerator.generate();

        assertThat(refreshTokenGenerator.hash(rawToken)).isEqualTo(refreshTokenGenerator.hash(rawToken));
    }
}
