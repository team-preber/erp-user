package com.preber.erpuser.auth.application.service;

import com.preber.erpuser.auth.api.dto.request.ChangePasswordRequest;
import com.preber.erpuser.auth.api.dto.request.LoginRequest;
import com.preber.erpuser.auth.api.dto.response.LoginResponse;
import com.preber.erpuser.auth.application.dto.AuthResult;
import com.preber.erpuser.auth.domain.LoginAffiliation;
import com.preber.erpuser.auth.domain.RefreshToken;
import com.preber.erpuser.auth.domain.UserCredential;
import com.preber.erpuser.auth.domain.repository.RefreshTokenRepository;
import com.preber.erpuser.auth.domain.repository.UserCredentialRepository;
import com.preber.erpuser.auth.exception.UserAuthErrorCode;
import com.preber.erpuser.auth.exception.UserAuthException;
import com.preber.erpuser.auth.infra.password.PasswordCheckLimiter;
import com.preber.erpuser.auth.infra.password.PasswordPolicy;
import com.preber.erpuser.auth.infra.token.AccessToken;
import com.preber.erpuser.auth.infra.token.AccessTokenIssuer;
import com.preber.erpuser.auth.infra.token.JwtProperties;
import com.preber.erpuser.auth.infra.token.RefreshTokenGenerator;
import com.preber.erpuser.user.domain.LoginHistory;
import com.preber.erpuser.user.domain.User;
import com.preber.erpuser.user.domain.repository.LoginHistoryRepository;
import com.preber.erpuser.user.domain.repository.UserRepository;
import com.preber.erpuser.user.exception.UserErrorCode;
import com.preber.erpuser.user.exception.UserException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;

/**
 * 로그인, 재발급, 로그아웃
 */
@Slf4j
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
    private final PasswordPolicy passwordPolicy;
    private final PasswordCheckLimiter passwordCheckLimiter;
    private final AccessTokenIssuer accessTokenIssuer;
    private final RefreshTokenGenerator refreshTokenGenerator;
    private final JwtProperties jwtProperties;
    private final Clock clock;
    private final TransactionOperations transactionOperations;

    /**
     * 1. 짧은 트랜잭션에서 사용자와 비밀번호 해시를 읽고 DB 커넥션을 돌려준다
     * 2. 사번, 비밀번호 확인 (사번 없음, 비밀번호 틀림 모두 INVALID_CREDENTIALS)
     * 3. 고른 소속과 계정 역할 확인 (AFFILIATION_MISMATCH). 비밀번호를 모르면 계정 구분을 알아낼 수 없도록 비밀번호 확인 뒤에 함
     * 4. 쓰기 트랜잭션 하나에서 completeLogin 실행
     * BCrypt 비교는 CPU만 오래 쓰므로 그동안 커넥션을 잡지 않고, 동시에 비교하는 수를 제한한다(넘치면 503 LOGIN_BUSY).
     * 클래스에 @Transactional(readOnly = true)가 있어, NOT_SUPPORTED가 없으면 login 전체가 한 트랜잭션으로 묶인다.
     * 2, 3에서 거절되면 토큰, 로그인 기록, 마지막 로그인 시각을 남기지 않는다.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public AuthResult login(LoginRequest request, String ipAddress, String userAgent) {
        LoginAccount account = transactionOperations.execute(status -> findLoginAccount(request.employeeNumber()));
        passwordCheckLimiter.run(() -> verifyPassword(request.password(), account.credential()));
        verifyAffiliation(request.affiliation(), account.user());

        Long userId = account.user().getId();
        String verifiedPasswordHash = account.credential().getPasswordHash();
        return transactionOperations.execute(status ->
                completeLogin(userId, verifiedPasswordHash, request.affiliation(), ipAddress, userAgent));
    }

    /**
     * 1. 비밀번호 비교 중에 바뀐 값이 있을 수 있어 사용자와 자격 증명을 다시 읽는다
     *    해시가 검증한 값과 다르면 INVALID_CREDENTIALS, 역할이 바뀌어 소속이 다르면 AFFILIATION_MISMATCH
     * 2. 비활성 계정 거부 (비밀번호가 맞을 때만 ACCOUNT_INACTIVE를 알려줌)
     * 3. 마지막 로그인 시각, 로그인 기록 저장
     * 4. access token + 새 계열의 refresh token 발급
     */
    private AuthResult completeLogin(Long userId, String verifiedPasswordHash, LoginAffiliation affiliation,
                                     String ipAddress, String userAgent) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserAuthException(UserAuthErrorCode.INVALID_CREDENTIALS));
        UserCredential credential = userCredentialRepository.findById(userId)
                .orElseThrow(() -> new UserAuthException(UserAuthErrorCode.INVALID_CREDENTIALS));
        if (!credential.getPasswordHash().equals(verifiedPasswordHash)) {
            throw new UserAuthException(UserAuthErrorCode.INVALID_CREDENTIALS);
        }
        verifyAffiliation(affiliation, user);

        Instant now = clock.instant();
        // INACTIVE면 ACCOUNT_INACTIVE(403). 변경 감지로 last_login_at이 저장된다.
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

    /**
     * RTR 재발급
     * 실패 응답은 모두 INVALID_REFRESH_TOKEN(401). 재사용 감지는 응답이 아니라 [SECURITY] 로그로만 남긴다.
     * 재사용 감지, 비활성 계정 경로는 family 폐기 후 예외를 던지므로 이 두 예외로 끝나도 커밋한다.
     */
    @Transactional(noRollbackFor = {UserAuthException.class, UserException.class})
    public AuthResult refresh(String refreshToken, String ipAddress, String userAgent) {
        RefreshToken token = findRefreshToken(refreshToken);
        Instant now = clock.instant();

        // 같은 토큰으로 동시에 와도 행 잠금 때문에 한 요청만 1행을 얻는다.
        if (refreshTokenRepository.markUsedIfUsable(token.getId(), now) == 0) {
            throw rejectUnusableToken(token.getId(), now, ipAddress, userAgent);
        }

        // 역할, 소속, 상태는 DB에서 다시 읽어 새 access token에 반영한다.
        User user = userRepository.findById(token.getUserId())
                .orElseThrow(() -> new UserAuthException(UserAuthErrorCode.INVALID_REFRESH_TOKEN));
        if (!user.getStatus().canLogin()) {
            refreshTokenRepository.revokeFamily(token.getFamilyId(), now);
            throw new UserException(UserErrorCode.ACCOUNT_INACTIVE);
        }
        UserCredential credential = userCredentialRepository.findById(user.getId())
                .orElseThrow(() -> new UserAuthException(UserAuthErrorCode.INVALID_REFRESH_TOKEN));

        // 같은 계열로 교체하고 만료 시각은 계열 최초 발급 기준을 그대로 이어받는다.
        String newRefreshToken = saveRefreshToken(user.getId(), token.getFamilyId(), token.getExpiresAt());
        return issue(user, credential.isPasswordChangeRequired(), newRefreshToken, token.getExpiresAt());
    }

    /**
     * AU-04 비밀번호 변경. PENDING 토큰으로도 호출할 수 있다.
     * 1. 비활성 계정은 거부 (403 ACCOUNT_INACTIVE). Access Token이 만료 전이라 요청이 들어올 수 있다
     * 2. 현재 비밀번호 확인 (400 INVALID_CURRENT_PASSWORD), 새 비밀번호 규칙 (400 PASSWORD_POLICY_VIOLATION),
     *    현재와 같은 비밀번호 거부 (400 PASSWORD_SAME_AS_CURRENT)
     * 3. 새 해시 저장, 변경 필요 해제, PENDING이면 ACTIVE
     * 4. 모든 Refresh Token 계열을 폐기하고(다른 기기 로그아웃) 새 계열로 Access, Refresh Token 발급
     */
    @Transactional
    public AuthResult changePassword(Long userId, ChangePasswordRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserException(UserErrorCode.USER_NOT_FOUND));
        if (!user.getStatus().canLogin()) {
            throw new UserException(UserErrorCode.ACCOUNT_INACTIVE);
        }
        UserCredential credential = userCredentialRepository.findById(userId)
                .orElseThrow(() -> new IllegalStateException("자격 증명이 없는 사용자입니다. userId=" + userId));
        // 72바이트를 넘는 값은 BCrypt가 비교하지 못하고, 저장된 비밀번호일 수도 없다.
        if (PasswordPolicy.exceedsBcryptLimit(request.currentPassword())
                || !passwordEncoder.matches(request.currentPassword(), credential.getPasswordHash())) {
            throw new UserAuthException(UserAuthErrorCode.INVALID_CURRENT_PASSWORD);
        }
        passwordPolicy.validate(request.newPassword());
        if (request.newPassword().equals(request.currentPassword())) {
            throw new UserAuthException(UserAuthErrorCode.PASSWORD_SAME_AS_CURRENT);
        }

        Instant now = clock.instant();
        credential.changePassword(passwordEncoder.encode(request.newPassword()), now);
        if (user.getStatus().canActivate()) {
            user.activate();
        }
        // 벌크 UPDATE가 앞의 변경을 먼저 flush하고 영속성 컨텍스트를 비우므로, 엔티티 변경을 모두 마친 뒤 호출한다.
        refreshTokenRepository.revokeAllByUserId(userId, now);

        Instant refreshTokenExpiresAt = now.plus(jwtProperties.refreshTokenTtl());
        String refreshToken = saveRefreshToken(userId, UUID.randomUUID(), refreshTokenExpiresAt);
        return issue(user, false, refreshToken, refreshTokenExpiresAt);
    }

    /**
     * 로그아웃. 토큰이 속한 계열 전체를 폐기한다.
     * 쿠키가 없거나 모르는 토큰이어도 그대로 끝낸다(여러 번 호출해도 결과 같음).
     */
    @Transactional
    public void logout(String refreshToken) {
        if (isBlank(refreshToken)) {
            return;
        }
        refreshTokenRepository.findByTokenHash(refreshTokenGenerator.hash(refreshToken))
                .ifPresent(token -> refreshTokenRepository.revokeFamily(token.getFamilyId(), clock.instant()));
    }

    // 사번이 없으면 user와 credential 모두 null
    // 비교 단계에서 더미 해시로 같은 비용을 들인 뒤 실패로 처리
    private LoginAccount findLoginAccount(String employeeNumber) {
        User user = userRepository.findByEmployeeNumber(employeeNumber).orElse(null);
        if (user == null) {
            return new LoginAccount(null, null);
        }
        return new LoginAccount(user, userCredentialRepository.findById(user.getId()).orElse(null));
    }

    private void verifyPassword(String rawPassword, UserCredential credential) {
        String passwordHash = credential == null ? DUMMY_PASSWORD_HASH : credential.getPasswordHash();
        boolean matched = passwordEncoder.matches(rawPassword, passwordHash);
        if (credential == null || !matched) {
            throw new UserAuthException(UserAuthErrorCode.INVALID_CREDENTIALS);
        }
    }

    private static void verifyAffiliation(LoginAffiliation affiliation, User user) {
        if (!affiliation.matches(user.getRole())) {
            throw new UserAuthException(UserAuthErrorCode.AFFILIATION_MISMATCH);
        }
    }

    private RefreshToken findRefreshToken(String refreshToken) {
        if (isBlank(refreshToken)) {
            log.debug("refresh 거부: 쿠키 없음");
            throw new UserAuthException(UserAuthErrorCode.INVALID_REFRESH_TOKEN);
        }
        return refreshTokenRepository.findByTokenHash(refreshTokenGenerator.hash(refreshToken))
                .orElseThrow(() -> {
                    log.debug("refresh 거부: 등록되지 않은 토큰");
                    return new UserAuthException(UserAuthErrorCode.INVALID_REFRESH_TOKEN);
                });
    }

    /**
     * markUsedIfUsable이 0행일 때 이유를 판단해 로그를 남기고, 던질 예외를 돌려준다.
     * markUsedIfUsable이 영속성 컨텍스트를 비웠으므로 토큰을 DB에서 다시 읽어 최신 used_at을 본다.
     */
    private UserAuthException rejectUnusableToken(Long tokenId, Instant now, String ipAddress, String userAgent) {
        RefreshToken current = refreshTokenRepository.findById(tokenId).orElse(null);
        if (current == null || !current.isUsed()) {
            log.debug("refresh 거부: 폐기 또는 만료된 토큰. tokenId={}", tokenId);
            return new UserAuthException(UserAuthErrorCode.INVALID_REFRESH_TOKEN);
        }

        Duration elapsed = Duration.between(current.getUsedAt(), now);
        if (elapsed.compareTo(jwtProperties.refreshReuseGrace()) <= 0) {
            // 여러 탭의 동시 재발급, 응답 유실 재전송 같은 정상 중복 요청
            log.info("refresh 거부: 유예 시간 안의 중복 요청. tokenId={}, elapsedMs={}", tokenId, elapsed.toMillis());
            return new UserAuthException(UserAuthErrorCode.INVALID_REFRESH_TOKEN);
        }

        refreshTokenRepository.revokeFamily(current.getFamilyId(), now);
        log.warn("[SECURITY] refresh token 재사용 감지, 계열 폐기. userId={}, familyId={}, tokenId={}, elapsedMs={}, ip={}, userAgent={}",
                current.getUserId(), current.getFamilyId(), tokenId, elapsed.toMillis(), ipAddress, userAgent);
        return new UserAuthException(UserAuthErrorCode.INVALID_REFRESH_TOKEN);
    }

    // DB에는 해시만 저장하고 원문은 쿠키로 내려보내도록 반환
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

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    // 비밀번호를 비교하려고 읽은 값. 트랜잭션이 끝난 뒤의 엔티티라 저장에는 쓰지 않는다.
    private record LoginAccount(User user, UserCredential credential) {
    }
}
