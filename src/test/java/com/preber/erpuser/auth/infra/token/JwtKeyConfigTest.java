package com.preber.erpuser.auth.infra.token;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.RSAKey;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

class JwtKeyConfigTest {

    // erp-common-security testFixtures의 테스트 키 한 쌍
    private static final Resource TEST_PRIVATE_KEY = new ClassPathResource("erp-security-test/test-private.pem");
    private static final Resource TEST_PUBLIC_KEY = new ClassPathResource("erp-security-test/test-public.pem");

    private final JwtKeyConfig jwtKeyConfig = new JwtKeyConfig();

    private static JwtProperties properties(Resource privateKey, Resource publicKey) {
        return new JwtProperties("erp-auth", "erp-api", "test-key", privateKey, publicKey,
                Duration.ofMinutes(30), Duration.ofDays(7), Duration.ofSeconds(10));
    }

    private static Resource pem(String type, byte[] der) {
        String body = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII)).encodeToString(der);
        String pem = "-----BEGIN " + type + "-----\n" + body + "\n-----END " + type + "-----\n";
        return new ByteArrayResource(pem.getBytes(StandardCharsets.US_ASCII));
    }

    @Test
    @DisplayName("한 쌍인 키로 kid가 붙은 서명 키를 만든다")
    void createsSigningKey() {
        RSAKey signingKey = jwtKeyConfig.jwtSigningKey(properties(TEST_PRIVATE_KEY, TEST_PUBLIC_KEY));

        assertThat(signingKey.getKeyID()).isEqualTo("test-key");
        assertThat(signingKey.isPrivate()).isTrue();
    }

    @Test
    @DisplayName("인코더로 서명한 토큰을 공개키로 검증할 수 있고, 헤더에 kid가 들어간다")
    void signedTokenIsVerifiableWithPublicKey() throws JOSEException {
        RSAKey signingKey = jwtKeyConfig.jwtSigningKey(properties(TEST_PRIVATE_KEY, TEST_PUBLIC_KEY));
        JwtEncoder encoder = jwtKeyConfig.jwtEncoder(signingKey);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("erp-auth")
                .subject("1")
                .expiresAt(Instant.now().plusSeconds(60))
                .build();

        Jwt encoded = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(), claims));
        JwtDecoder decoder = NimbusJwtDecoder.withPublicKey(signingKey.toRSAPublicKey()).build();
        Jwt decoded = decoder.decode(encoded.getTokenValue());

        assertThat(decoded.getSubject()).isEqualTo("1");
        assertThat(decoded.getHeaders()).containsEntry("kid", "test-key");
    }

    @Test
    @DisplayName("개인키와 공개키가 한 쌍이 아니면 시작 시점에 실패한다")
    void rejectsMismatchedKeyPair() throws NoSuchAlgorithmException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair otherPair = generator.generateKeyPair();
        Resource otherPublicKey = pem("PUBLIC KEY", otherPair.getPublic().getEncoded());

        Throwable thrown = catchThrowable(() -> jwtKeyConfig.jwtSigningKey(properties(TEST_PRIVATE_KEY, otherPublicKey)));

        assertThat(thrown).isInstanceOf(IllegalStateException.class);
    }
}
