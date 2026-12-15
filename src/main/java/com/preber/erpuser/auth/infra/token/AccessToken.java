package com.preber.erpuser.auth.infra.token;

import java.time.Instant;

// 발급한 accessToken
public record AccessToken(
        String value,
        Instant expiresAt,
        long expiresIn
) {
}
