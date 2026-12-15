package com.preber.erpuser.auth.application.service;

import com.preber.erpuser.auth.api.dto.request.LoginRequest;
import com.preber.erpuser.auth.api.dto.response.LoginResponse;
import com.preber.erpuser.auth.application.dto.AuthResult;
import com.preber.erpuser.auth.domain.RefreshToken;
import com.preber.erpuser.auth.domain.UserCredential;
import com.preber.erpuser.auth.domain.repository.RefreshTokenRepository;
import com.preber.erpuser.auth.domain.repository.UserCredentialRepository;
import com.preber.erpuser.auth.exception.UserAuthErrorCode;
import com.preber.erpuser.auth.exception.UserAuthException;
import com.preber.erpuser.auth.infra.token.AccessToken;
import com.preber.erpuser.auth.infra.token.AccessTokenIssuer;
import com.preber.erpuser.auth.infra.token.JwtProperties;
import com.preber.erpuser.auth.infra.token.RefreshTokenGenerator;
import com.preber.erpuser.user.domain.LoginHistory;
import com.preber.erpuser.user.domain.User;
import com.preber.erpuser.user.domain.repository.LoginHistoryRepository;
import com.preber.erpuser.user.domain.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 로그인, 재발급, 로그아웃
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuthService {

    // 사번이 없을 때도 BCrypt 비교를 한 번 해서 응답 시간으로 사번 존재 여부를 유추할 가능성을 차단
    // 형식이 올바른 BCrypt 해시여야 실제 비교 비용이 든다(형식이 틀리면 matches가 바로 false).
    private static final String DUMMY_PASSWORD_HASH =
            new BCryptPasswordEncoder().encode("dummy-password-for-timing");

    private final UserRepository userRepository;
    private final UserCredentialRepository userCredentialRepository;
    private final LoginHistoryRepository loginHistoryRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final AccessTokenIssuer accessTokenIssuer;
    private final RefreshTokenGenerator refreshTokenGenerator;
    private final JwtProperties jwtProperties;
    private final Clock clock;

    /**
     * 1. 사번·비밀번호 확인 (사번 없음, 비밀번호 틀림 모두 INVALID_CREDENTIALS)
     * 2. 비활성 계정 거부 (비밀번호가 맞을 때만 ACCOUNT_INACTIVE를 알려줌)
     * 3. 마지막 로그인 시각, 로그인 기록 저장
     * 4. access token + 새 계열의 refresh token 발급
     */
    @Transactional
    public AuthResult login(LoginRequest request, String ipAddress, String userAgent) {
        User user = userRepository.findByEmployeeNumber(request.employeeNumber()).orElse(null);
        UserCredential credential = findCredential(user);
        verifyPassword(request.password(), credential);

        Instant now = clock.instant();
        // INACTIVE면 ACCOUNT_INACTIVE(403)
        // 변경 감지로 last_login_at이 저장
        user.recordLogin(now);
        loginHistoryRepository.save(LoginHistory.builder()
                .userId(user.getId())
                .loggedInAt(now)
                .ipAddress(ipAddress)
                .userAgent(userAgent)
                .build());

        // 로그인마다 새 계열을 시작하고, 계열 만료는 최초 발급 + refresh-token-ttl(7일)
        Instant refreshTokenExpiresAt = now.plus(jwtProperties.refreshTokenTtl());
        String refreshToken = saveRefreshToken(user.getId(), UUID.randomUUID(), refreshTokenExpiresAt);
        return issue(user, credential.isPasswordChangeRequired(), refreshToken, refreshTokenExpiresAt);
    }

    // 사번이 없으면 null
    // 비교 단계에서 더미 해시로 같은 비용을 들인 뒤 실패로 처리
    private UserCredential findCredential(User user) {
        if (user == null) {
            return null;
        }
        return userCredentialRepository.findById(user.getId()).orElse(null);
    }

    private void verifyPassword(String rawPassword, UserCredential credential) {
        String passwordHash = credential == null ? DUMMY_PASSWORD_HASH : credential.getPasswordHash();
        boolean matched = passwordEncoder.matches(rawPassword, passwordHash);
        if (credential == null || !matched) {
            throw new UserAuthException(UserAuthErrorCode.INVALID_CREDENTIALS);
        }
    }

    // DB에는 해시만 저장하고 원문은 쿠키로 내려보내도록 반환
    // 재발급도 같은 메서드를 사용
    private String saveRefreshToken(Long userId, UUID familyId, Instant expiresAt) {
        String refreshToken = refreshTokenGenerator.generate();
        refreshTokenRepository.save(RefreshToken.builder()
                .userId(userId)
                .tokenHash(refreshTokenGenerator.hash(refreshToken))
                .familyId(familyId)
                .expiresAt(expiresAt)
                .build());
        return refreshToken;
    }

    private AuthResult issue(User user, boolean passwordChangeRequired, String refreshToken, Instant refreshTokenExpiresAt) {
        AccessToken accessToken = accessTokenIssuer.issue(user, passwordChangeRequired);
        LoginResponse response = LoginResponse.of(accessToken, user, passwordChangeRequired);
        return new AuthResult(response, refreshToken, refreshTokenExpiresAt);
    }
}
