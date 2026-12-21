package com.preber.erpuser.auth.infra.token;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import java.io.IOException;
import java.io.InputStream;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.security.converter.RsaKeyConverters;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * 토큰 서명 키와 JwtEncoder 설정
 */
@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class JwtKeyConfig {

    // 서명용 키
    // JWKS 엔드포인트는 이 키의 공개 부분만 내보낸다.
    @Bean
    public RSAKey jwtSigningKey(JwtProperties properties) {
        RSAPublicKey publicKey = readPublicKey(properties.publicKeyLocation());
        RSAPrivateKey privateKey = readPrivateKey(properties.privateKeyLocation());
        // 한 쌍이 아니면 이 서버가 서명한 토큰을 다른 서비스가 모두 거부하므로 시작 시점에 차단
        if (!publicKey.getModulus().equals(privateKey.getModulus())) {
            throw new IllegalStateException("erp.jwt 개인키와 공개키가 한 쌍이 아닙니다.");
        }
        return new RSAKey.Builder(publicKey)
                .privateKey(privateKey)
                .keyID(properties.keyId())
                .keyUse(KeyUse.SIGNATURE)
                .algorithm(JWSAlgorithm.RS256)
                .build();
    }

    // 키가 하나뿐이라 NimbusJwtEncoder가 이 키를 골라 서명하고, 헤더에 kid를 자동으로 주입
    @Bean
    public JwtEncoder jwtEncoder(RSAKey jwtSigningKey) {
        JWKSource<SecurityContext> jwkSource = new ImmutableJWKSet<>(new JWKSet(jwtSigningKey));
        return new NimbusJwtEncoder(jwkSource);
    }

    private static RSAPublicKey readPublicKey(Resource location) {
        try (InputStream inputStream = location.getInputStream()) {
            return RsaKeyConverters.x509().convert(inputStream);
        } catch (IOException exception) {
            throw new IllegalStateException("JWT 공개키를 읽을 수 없습니다: " + location, exception);
        }
    }

    private static RSAPrivateKey readPrivateKey(Resource location) {
        try (InputStream inputStream = location.getInputStream()) {
            return RsaKeyConverters.pkcs8().convert(inputStream);
        } catch (IOException exception) {
            throw new IllegalStateException("JWT 개인키를 읽을 수 없습니다: " + location, exception);
        }
    }
}
