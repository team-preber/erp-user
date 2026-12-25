package com.preber.erpuser.auth.application.service;

import static com.preber.erpuser.auth.domain.fixture.RefreshTokenFixture.refreshTokenWithId;
import static com.preber.erpuser.user.domain.fixture.UserFixture.branchStaffWithId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static com.preber.erpuser.auth.domain.fixture.RefreshTokenFixture.usedRefreshTokenWithId;

import com.preber.erpcommon.web.exception.BusinessException;
import com.preber.erpcommon.web.exception.ErrorCode;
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
import com.preber.erpuser.auth.infra.password.PasswordCheckLimiter;
import com.preber.erpuser.auth.infra.password.PasswordCheckProperties;
import com.preber.erpuser.auth.infra.password.PasswordPolicy;
import com.preber.erpuser.auth.infra.password.PasswordPolicyProperties;
import com.preber.erpuser.auth.infra.token.AccessToken;
import com.preber.erpuser.auth.infra.token.AccessTokenIssuer;
import com.preber.erpuser.auth.infra.token.JwtProperties;
import com.preber.erpuser.auth.infra.token.RefreshTokenGenerator;
import com.preber.erpuser.user.domain.LoginHistory;
import com.preber.erpuser.user.domain.Role;
import com.preber.erpuser.user.domain.User;
import com.preber.erpuser.user.domain.UserStatus;
import com.preber.erpuser.user.domain.repository.LoginHistoryRepository;
import com.preber.erpuser.user.domain.repository.UserRepository;
import com.preber.erpuser.user.exception.UserErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionOperations;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-15T01:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final Duration REUSE_GRACE = Duration.ofSeconds(10);
    private static final JwtProperties PROPERTIES = new JwtProperties(
            "erp-auth", "erp-api", "test-key",
            new ClassPathResource("erp-security-test/test-private.pem"),
            new ClassPathResource("erp-security-test/test-public.pem"),
            Duration.ofMinutes(5), Duration.ofDays(7), REUSE_GRACE);

    private static final Long USER_ID = 1L;
    private static final Long WAREHOUSE_ID = 10L;
    private static final String EMPLOYEE_NUMBER = "BR001";
    private static final String PASSWORD = "Password1!";
    private static final String IP_ADDRESS = "203.0.113.10";
    private static final String USER_AGENT = "Mozilla/5.0";
    private static final AccessToken ACCESS_TOKEN = new AccessToken("access-token", NOW.plusSeconds(300), 300);

    // 실제 BCrypt를 쓰되 테스트 속도를 위해 강도 4 사용(운영은 10)
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);
    private final RefreshTokenGenerator refreshTokenGenerator = new RefreshTokenGenerator();

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserCredentialRepository userCredentialRepository;

    @Mock
    private LoginHistoryRepository loginHistoryRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private AccessTokenIssuer accessTokenIssuer;

    private AuthService authService;
    private User user;

    @BeforeEach
    void setUp() {
        authService = new AuthService(userRepository, userCredentialRepository, loginHistoryRepository,
                refreshTokenRepository, passwordEncoder, new PasswordPolicy(new PasswordPolicyProperties(null, null)),
                new PasswordCheckLimiter(new PasswordCheckProperties(1, Duration.ofSeconds(1))),
                accessTokenIssuer, refreshTokenGenerator,
                PROPERTIES, FIXED_CLOCK, TransactionOperations.withoutTransaction());
        user = branchStaffWithId(USER_ID, EMPLOYEE_NUMBER, WAREHOUSE_ID);
    }

    private static LoginRequest loginRequest(String password) {
        return new LoginRequest(EMPLOYEE_NUMBER, password, LoginAffiliation.BRANCH);
    }

    private UserCredential credentialWithPassword(String rawPassword) {
        return UserCredential.builder()
                .userId(USER_ID)
                .passwordHash(passwordEncoder.encode(rawPassword))
                .build();
    }

    private void givenUserWithPassword(String rawPassword) {
        given(userRepository.findByEmployeeNumber(EMPLOYEE_NUMBER)).willReturn(Optional.of(user));
        given(userCredentialRepository.findById(USER_ID)).willReturn(Optional.of(credentialWithPassword(rawPassword)));
    }

    private static void assertErrorCode(Throwable thrown, ErrorCode errorCode) {
        assertThat(thrown).isInstanceOfSatisfying(BusinessException.class,
                exception -> assertThat(exception.getErrorCode()).isEqualTo(errorCode));
    }

    @Nested
    @DisplayName("로그인 성공")
    class LoginSuccess {

        @BeforeEach
        void setUp() {
            givenUserWithPassword(PASSWORD);
            given(userRepository.findById(USER_ID)).willReturn(Optional.of(user));
            given(accessTokenIssuer.issue(any(User.class), anyBoolean())).willReturn(ACCESS_TOKEN);
        }

        @Test
        @DisplayName("access token과 사용자 정보를 응답하고, 첫 로그인이면 비밀번호 변경 필요로 표시한다")
        void returnsLoginResponse() {
            AuthResult result = authService.login(loginRequest(PASSWORD), IP_ADDRESS, USER_AGENT);

            LoginResponse response = result.response();
            assertThat(response.accessToken()).isEqualTo("access-token");
            assertThat(response.tokenType()).isEqualTo("Bearer");
            assertThat(response.expiresIn()).isEqualTo(300);
            assertThat(response.passwordChangeRequired()).isTrue();
            assertThat(response.user().id()).isEqualTo(USER_ID);
            assertThat(response.user().role()).isEqualTo(Role.BRANCH_STAFF);
            assertThat(response.user().warehouseId()).isEqualTo(WAREHOUSE_ID);
            verify(accessTokenIssuer).issue(user, true);
        }

        @Test
        @DisplayName("refresh token은 해시로 저장하고, 새 계열로 7일 뒤 만료된다")
        void savesHashedRefreshTokenInNewFamily() {
            AuthResult result = authService.login(loginRequest(PASSWORD), IP_ADDRESS, USER_AGENT);

            ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
            verify(refreshTokenRepository).save(captor.capture());
            RefreshToken saved = captor.getValue();
            assertThat(saved.getUserId()).isEqualTo(USER_ID);
            assertThat(saved.getTokenHash()).isEqualTo(refreshTokenGenerator.hash(result.refreshToken()));
            assertThat(saved.getTokenHash()).isNotEqualTo(result.refreshToken());
            assertThat(saved.getFamilyId()).isNotNull();
            assertThat(saved.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
            assertThat(result.refreshTokenExpiresAt()).isEqualTo(saved.getExpiresAt());
        }

        @Test
        @DisplayName("마지막 로그인 시각과 로그인 기록(IP, User-Agent)을 남긴다")
        void recordsLogin() {
            authService.login(loginRequest(PASSWORD), IP_ADDRESS, USER_AGENT);

            assertThat(user.getLastLoginAt()).isEqualTo(NOW);
            ArgumentCaptor<LoginHistory> captor = ArgumentCaptor.forClass(LoginHistory.class);
            verify(loginHistoryRepository).save(captor.capture());
            LoginHistory history = captor.getValue();
            assertThat(history.getUserId()).isEqualTo(USER_ID);
            assertThat(history.getLoggedInAt()).isEqualTo(NOW);
            assertThat(history.getIpAddress()).isEqualTo(IP_ADDRESS);
            assertThat(history.getUserAgent()).isEqualTo(USER_AGENT);
        }

        @Test
        @DisplayName("로그인할 때마다 다른 계열을 만든다")
        void startsNewFamilyEveryLogin() {
            authService.login(loginRequest(PASSWORD), IP_ADDRESS, USER_AGENT);
            authService.login(loginRequest(PASSWORD), IP_ADDRESS, USER_AGENT);

            ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
            verify(refreshTokenRepository, times(2)).save(captor.capture());
            assertThat(captor.getAllValues().get(0).getFamilyId())
                    .isNotEqualTo(captor.getAllValues().get(1).getFamilyId());
        }
    }

    @Nested
    @DisplayName("로그인 소속 확인")
    class LoginAffiliationCheck {

        private void givenUser(User loginUser) {
            given(userRepository.findByEmployeeNumber(EMPLOYEE_NUMBER)).willReturn(Optional.of(loginUser));
            given(userCredentialRepository.findById(USER_ID)).willReturn(Optional.of(credentialWithPassword(PASSWORD)));
        }

        private User userWithRole(Role role) {
            User loginUser = User.builder()
                    .employeeNumber(EMPLOYEE_NUMBER)
                    .name("김사원")
                    .role(role)
                    .warehouseId(role.isBranch() ? WAREHOUSE_ID : null)
                    .warehouseName(role.isBranch() ? "강남지점" : "본사")
                    .build();
            ReflectionTestUtils.setField(loginUser, "id", USER_ID);
            return loginUser;
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({
                "ADMIN, ADMIN",
                "HQ_MANAGER, HQ",
                "HQ_STAFF, HQ",
                "BRANCH_MANAGER, BRANCH",
                "BRANCH_STAFF, BRANCH"
        })
        @DisplayName("역할에 맞는 소속을 고르면 로그인된다")
        void logsInWithMatchingAffiliation(Role role, LoginAffiliation affiliation) {
            User loginUser = userWithRole(role);
            givenUser(loginUser);
            given(userRepository.findById(USER_ID)).willReturn(Optional.of(loginUser));
            given(accessTokenIssuer.issue(any(User.class), anyBoolean())).willReturn(ACCESS_TOKEN);

            AuthResult result = authService.login(new LoginRequest(EMPLOYEE_NUMBER, PASSWORD, affiliation),
                    IP_ADDRESS, USER_AGENT);

            assertThat(result.response().user().role()).isEqualTo(role);
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({
                "ADMIN, HQ",
                "ADMIN, BRANCH",
                "HQ_MANAGER, ADMIN",
                "HQ_STAFF, BRANCH",
                "BRANCH_MANAGER, HQ",
                "BRANCH_STAFF, ADMIN"
        })
        @DisplayName("고른 소속이 역할과 다르면 AFFILIATION_MISMATCH이고 토큰, 로그인 기록, 마지막 로그인 시각을 남기지 않는다")
        void rejectsMismatchedAffiliation(Role role, LoginAffiliation affiliation) {
            User loginUser = userWithRole(role);
            givenUser(loginUser);

            Throwable thrown = catchThrowable(() -> authService.login(
                    new LoginRequest(EMPLOYEE_NUMBER, PASSWORD, affiliation), IP_ADDRESS, USER_AGENT));

            assertErrorCode(thrown, UserAuthErrorCode.AFFILIATION_MISMATCH);
            assertThat(loginUser.getLastLoginAt()).isNull();
            verifyNoInteractions(loginHistoryRepository, refreshTokenRepository, accessTokenIssuer);
        }

        @Test
        @DisplayName("비밀번호가 틀리면 소속이 달라도 INVALID_CREDENTIALS (계정 구분을 알리지 않음)")
        void hidesAffiliationOnWrongPassword() {
            givenUser(userWithRole(Role.ADMIN));

            Throwable thrown = catchThrowable(() -> authService.login(
                    new LoginRequest(EMPLOYEE_NUMBER, "wrong-password", LoginAffiliation.BRANCH), IP_ADDRESS, USER_AGENT));

            assertErrorCode(thrown, UserAuthErrorCode.INVALID_CREDENTIALS);
        }

        @Test
        @DisplayName("비활성 계정이어도 소속이 다르면 소속 오류를 먼저 알린다")
        void checksAffiliationBeforeInactive() {
            User loginUser = userWithRole(Role.HQ_STAFF);
            loginUser.deactivate();
            givenUser(loginUser);

            Throwable thrown = catchThrowable(() -> authService.login(
                    new LoginRequest(EMPLOYEE_NUMBER, PASSWORD, LoginAffiliation.BRANCH), IP_ADDRESS, USER_AGENT));

            assertErrorCode(thrown, UserAuthErrorCode.AFFILIATION_MISMATCH);
        }
    }

    @Nested
    @DisplayName("로그인 실패")
    class LoginFailure {

        @Test
        @DisplayName("없는 사번이면 INVALID_CREDENTIALS이고 토큰을 만들지 않는다")
        void rejectsUnknownEmployeeNumber() {
            given(userRepository.findByEmployeeNumber(EMPLOYEE_NUMBER)).willReturn(Optional.empty());

            Throwable thrown = catchThrowable(() -> authService.login(loginRequest(PASSWORD), IP_ADDRESS, USER_AGENT));

            assertErrorCode(thrown, UserAuthErrorCode.INVALID_CREDENTIALS);
            verify(refreshTokenRepository, never()).save(any());
        }

        @Test
        @DisplayName("비밀번호가 틀리면 INVALID_CREDENTIALS이고 아무것도 기록하지 않는다")
        void rejectsWrongPassword() {
            givenUserWithPassword(PASSWORD);

            Throwable thrown = catchThrowable(() -> authService.login(loginRequest("wrong-password"), IP_ADDRESS, USER_AGENT));

            assertErrorCode(thrown, UserAuthErrorCode.INVALID_CREDENTIALS);
            assertThat(user.getLastLoginAt()).isNull();
            verify(userRepository, never()).findById(any());
            verify(loginHistoryRepository, never()).save(any());
            verify(refreshTokenRepository, never()).save(any());
        }

        @Test
        @DisplayName("비밀번호가 맞아도 비활성 계정이면 ACCOUNT_INACTIVE")
        void rejectsInactiveUser() {
            givenUserWithPassword(PASSWORD);
            given(userRepository.findById(USER_ID)).willReturn(Optional.of(user));
            user.deactivate();

            Throwable thrown = catchThrowable(() -> authService.login(loginRequest(PASSWORD), IP_ADDRESS, USER_AGENT));

            assertErrorCode(thrown, UserErrorCode.ACCOUNT_INACTIVE);
            verify(loginHistoryRepository, never()).save(any());
            verify(refreshTokenRepository, never()).save(any());
        }

        @Test
        @DisplayName("비활성 계정이라도 비밀번호가 틀리면 INVALID_CREDENTIALS (계정 상태를 알리지 않음)")
        void hidesInactiveStatusOnWrongPassword() {
            givenUserWithPassword(PASSWORD);
            user.deactivate();

            Throwable thrown = catchThrowable(() -> authService.login(loginRequest("wrong-password"), IP_ADDRESS, USER_AGENT));

            assertErrorCode(thrown, UserAuthErrorCode.INVALID_CREDENTIALS);
        }
    }

    @Nested
    @DisplayName("비밀번호를 비교하는 동안 계정이 바뀐 로그인")
    class LoginWithConcurrentChange {

        private void assertNothingSaved() {
            verifyNoInteractions(loginHistoryRepository, refreshTokenRepository, accessTokenIssuer);
        }

        @Test
        @DisplayName("비밀번호가 바뀌었으면 INVALID_CREDENTIALS이고 토큰과 로그인 기록을 남기지 않는다")
        void rejectsWhenPasswordChanged() {
            given(userRepository.findByEmployeeNumber(EMPLOYEE_NUMBER)).willReturn(Optional.of(user));
            given(userRepository.findById(USER_ID)).willReturn(Optional.of(user));
            given(userCredentialRepository.findById(USER_ID)).willReturn(
                    Optional.of(credentialWithPassword(PASSWORD)),
                    Optional.of(credentialWithPassword("NewPassword1!")));

            Throwable thrown = catchThrowable(() -> authService.login(loginRequest(PASSWORD), IP_ADDRESS, USER_AGENT));

            assertErrorCode(thrown, UserAuthErrorCode.INVALID_CREDENTIALS);
            assertThat(user.getLastLoginAt()).isNull();
            assertNothingSaved();
        }

        @Test
        @DisplayName("비활성화됐으면 처음 읽은 값이 활성이어도 ACCOUNT_INACTIVE")
        void rejectsWhenDeactivated() {
            givenUserWithPassword(PASSWORD);
            User deactivated = branchStaffWithId(USER_ID, EMPLOYEE_NUMBER, WAREHOUSE_ID);
            deactivated.deactivate();
            given(userRepository.findById(USER_ID)).willReturn(Optional.of(deactivated));

            Throwable thrown = catchThrowable(() -> authService.login(loginRequest(PASSWORD), IP_ADDRESS, USER_AGENT));

            assertErrorCode(thrown, UserErrorCode.ACCOUNT_INACTIVE);
            assertNothingSaved();
        }

        @Test
        @DisplayName("역할이 바뀌어 고른 소속과 달라졌으면 AFFILIATION_MISMATCH")
        void rejectsWhenRoleChanged() {
            givenUserWithPassword(PASSWORD);
            User movedToHeadquarters = User.builder()
                    .employeeNumber(EMPLOYEE_NUMBER)
                    .name("김사원")
                    .role(Role.HQ_STAFF)
                    .warehouseName("본사")
                    .build();
            given(userRepository.findById(USER_ID)).willReturn(Optional.of(movedToHeadquarters));

            Throwable thrown = catchThrowable(() -> authService.login(loginRequest(PASSWORD), IP_ADDRESS, USER_AGENT));

            assertErrorCode(thrown, UserAuthErrorCode.AFFILIATION_MISMATCH);
            assertNothingSaved();
        }
    }

    @Nested
    @DisplayName("재발급")
    class Refresh {

        private static final Long TOKEN_ID = 100L;
        private static final String RAW_TOKEN = "raw-refresh-token";
        private static final UUID FAMILY_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
        // 계열 최초 발급 후 2일이 지나 5일 남은 토큰
        private static final Instant FAMILY_EXPIRES_AT = NOW.plus(Duration.ofDays(5));

        private RefreshToken storedToken() {
            return refreshTokenWithId(TOKEN_ID, USER_ID, refreshTokenGenerator.hash(RAW_TOKEN), FAMILY_ID, FAMILY_EXPIRES_AT);
        }

        private void givenTokenFound() {
            given(refreshTokenRepository.findByTokenHash(refreshTokenGenerator.hash(RAW_TOKEN))).willReturn(Optional.of(storedToken()));
        }

        // markUsedIfUsable이 0행이고, 다시 읽은 토큰 상태가 current인 경우
        private void givenRotationRejected(RefreshToken current) {
            givenTokenFound();
            given(refreshTokenRepository.markUsedIfUsable(TOKEN_ID, NOW)).willReturn(0);
            given(refreshTokenRepository.findById(TOKEN_ID)).willReturn(Optional.of(current));
        }

        private RefreshToken usedAt(Instant usedAt) {
            return usedRefreshTokenWithId(TOKEN_ID, USER_ID, refreshTokenGenerator.hash(RAW_TOKEN), FAMILY_ID, FAMILY_EXPIRES_AT, usedAt);
        }

        @Nested
        @DisplayName("성공")
        class Success {

            @BeforeEach
            void setUp() {
                givenTokenFound();
                given(refreshTokenRepository.markUsedIfUsable(TOKEN_ID, NOW)).willReturn(1);
                given(userRepository.findById(USER_ID)).willReturn(Optional.of(user));
                given(accessTokenIssuer.issue(any(User.class), anyBoolean())).willReturn(ACCESS_TOKEN);
            }

            @Test
            @DisplayName("같은 계열, 같은 만료 시각으로 새 refresh token을 저장하고 새 원문을 돌려준다")
            void rotatesWithinSameFamily() {
                given(userCredentialRepository.findById(USER_ID)).willReturn(Optional.of(credentialWithPassword(PASSWORD)));

                AuthResult result = authService.refresh(RAW_TOKEN, IP_ADDRESS, USER_AGENT);

                ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
                verify(refreshTokenRepository).save(captor.capture());
                RefreshToken saved = captor.getValue();
                assertThat(saved.getFamilyId()).isEqualTo(FAMILY_ID);
                assertThat(saved.getExpiresAt()).isEqualTo(FAMILY_EXPIRES_AT);
                assertThat(saved.getTokenHash()).isEqualTo(refreshTokenGenerator.hash(result.refreshToken()));
                assertThat(result.refreshToken()).isNotEqualTo(RAW_TOKEN);
                assertThat(result.refreshTokenExpiresAt()).isEqualTo(FAMILY_EXPIRES_AT);
                assertThat(result.response().accessToken()).isEqualTo("access-token");
            }

            @Test
            @DisplayName("비밀번호 변경 필요 여부를 DB에서 다시 읽어 토큰에 반영한다")
            void readsPasswordChangeRequiredAgain() {
                UserCredential changed = credentialWithPassword(PASSWORD);
                changed.changePassword(passwordEncoder.encode("NewPassword1!"), NOW.minusSeconds(60));
                given(userCredentialRepository.findById(USER_ID)).willReturn(Optional.of(changed));

                AuthResult result = authService.refresh(RAW_TOKEN, IP_ADDRESS, USER_AGENT);

                assertThat(result.response().passwordChangeRequired()).isFalse();
                verify(accessTokenIssuer).issue(user, false);
            }
        }

        @Nested
        @DisplayName("거부")
        class Rejected {

            @ParameterizedTest(name = "[{0}]")
            @NullAndEmptySource
            @ValueSource(strings = {"  "})
            @DisplayName("쿠키가 없으면 INVALID_REFRESH_TOKEN이고 DB를 조회하지 않는다")
            void rejectsMissingCookie(String refreshToken) {
                Throwable thrown = catchThrowable(() -> authService.refresh(refreshToken, IP_ADDRESS, USER_AGENT));

                assertErrorCode(thrown, UserAuthErrorCode.INVALID_REFRESH_TOKEN);
                verifyNoInteractions(refreshTokenRepository);
            }

            @Test
            @DisplayName("등록되지 않은 토큰이면 INVALID_REFRESH_TOKEN")
            void rejectsUnknownToken() {
                given(refreshTokenRepository.findByTokenHash(refreshTokenGenerator.hash(RAW_TOKEN))).willReturn(Optional.empty());

                Throwable thrown = catchThrowable(() -> authService.refresh(RAW_TOKEN, IP_ADDRESS, USER_AGENT));

                assertErrorCode(thrown, UserAuthErrorCode.INVALID_REFRESH_TOKEN);
                verify(refreshTokenRepository, never()).markUsedIfUsable(any(), any());
            }

            @Test
            @DisplayName("폐기된(사용 전) 토큰이면 INVALID_REFRESH_TOKEN이고 계열을 다시 폐기하지 않는다")
            void rejectsRevokedToken() {
                RefreshToken revoked = storedToken();
                revoked.revoke(NOW.minusSeconds(60));
                givenRotationRejected(revoked);

                Throwable thrown = catchThrowable(() -> authService.refresh(RAW_TOKEN, IP_ADDRESS, USER_AGENT));

                assertErrorCode(thrown, UserAuthErrorCode.INVALID_REFRESH_TOKEN);
                verify(refreshTokenRepository, never()).revokeFamily(any(), any());
                verify(refreshTokenRepository, never()).save(any());
            }

            @ParameterizedTest(name = "사용 후 {0}초")
            @ValueSource(longs = {1, 5, 10})
            @DisplayName("유예 시간(10초) 안에 다시 오면 INVALID_REFRESH_TOKEN만 응답하고 계열은 유지한다")
            void keepsFamilyWithinGrace(long secondsSinceUsed) {
                givenRotationRejected(usedAt(NOW.minusSeconds(secondsSinceUsed)));

                Throwable thrown = catchThrowable(() -> authService.refresh(RAW_TOKEN, IP_ADDRESS, USER_AGENT));

                assertErrorCode(thrown, UserAuthErrorCode.INVALID_REFRESH_TOKEN);
                verify(refreshTokenRepository, never()).revokeFamily(any(), any());
                verify(refreshTokenRepository, never()).save(any());
            }

            @Test
            @DisplayName("유예 시간이 지나 다시 오면 재사용으로 보고 계열 전체를 폐기한다")
            void revokesFamilyOnReuse() {
                givenRotationRejected(usedAt(NOW.minus(REUSE_GRACE).minusMillis(1)));

                Throwable thrown = catchThrowable(() -> authService.refresh(RAW_TOKEN, IP_ADDRESS, USER_AGENT));

                assertErrorCode(thrown, UserAuthErrorCode.INVALID_REFRESH_TOKEN);
                verify(refreshTokenRepository).revokeFamily(FAMILY_ID, NOW);
                verify(refreshTokenRepository, never()).save(any());
                verify(accessTokenIssuer, never()).issue(any(), anyBoolean());
            }

            @Test
            @DisplayName("비활성 계정이면 계열을 폐기하고 ACCOUNT_INACTIVE")
            void revokesFamilyOfInactiveUser() {
                givenTokenFound();
                given(refreshTokenRepository.markUsedIfUsable(TOKEN_ID, NOW)).willReturn(1);
                user.deactivate();
                given(userRepository.findById(USER_ID)).willReturn(Optional.of(user));

                Throwable thrown = catchThrowable(() -> authService.refresh(RAW_TOKEN, IP_ADDRESS, USER_AGENT));

                assertErrorCode(thrown, UserErrorCode.ACCOUNT_INACTIVE);
                verify(refreshTokenRepository).revokeFamily(FAMILY_ID, NOW);
                verify(refreshTokenRepository, never()).save(any());
            }
        }
    }

    @Nested
    @DisplayName("로그아웃")
    class Logout {

        private static final String RAW_TOKEN = "raw-refresh-token";
        private static final UUID FAMILY_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");

        @Test
        @DisplayName("토큰이 속한 계열 전체를 폐기한다")
        void revokesFamily() {
            RefreshToken token = refreshTokenWithId(100L, USER_ID, refreshTokenGenerator.hash(RAW_TOKEN), FAMILY_ID, NOW.plus(Duration.ofDays(7)));
            given(refreshTokenRepository.findByTokenHash(refreshTokenGenerator.hash(RAW_TOKEN))).willReturn(Optional.of(token));

            authService.logout(RAW_TOKEN);

            verify(refreshTokenRepository).revokeFamily(FAMILY_ID, NOW);
        }

        @ParameterizedTest(name = "[{0}]")
        @NullAndEmptySource
        @DisplayName("쿠키가 없으면 아무것도 하지 않는다")
        void ignoresMissingCookie(String refreshToken) {
            authService.logout(refreshToken);

            verifyNoInteractions(refreshTokenRepository);
        }

        @Test
        @DisplayName("등록되지 않은 토큰이면 아무것도 폐기하지 않는다")
        void ignoresUnknownToken() {
            given(refreshTokenRepository.findByTokenHash(refreshTokenGenerator.hash(RAW_TOKEN))).willReturn(Optional.empty());

            authService.logout(RAW_TOKEN);

            verify(refreshTokenRepository, never()).revokeFamily(any(), any());
        }
    }

    @Nested
    @DisplayName("비밀번호 변경 (AU-04)")
    class ChangePassword {

        private static final String NEW_PASSWORD = "Parts2026!";

        private UserCredential credential;

        @BeforeEach
        void setUp() {
            credential = credentialWithPassword(PASSWORD);
            given(userRepository.findById(USER_ID)).willReturn(Optional.of(user));
        }

        private void givenCredential() {
            given(userCredentialRepository.findById(USER_ID)).willReturn(Optional.of(credential));
        }

        private AuthResult change(String currentPassword, String newPassword) {
            return authService.changePassword(USER_ID, new ChangePasswordRequest(currentPassword, newPassword));
        }

        @Test
        @DisplayName("새 해시를 저장하고 변경 필요를 해제하며, PENDING 계정은 ACTIVE가 된다")
        void changesPasswordAndActivates() {
            givenCredential();
            given(accessTokenIssuer.issue(any(User.class), anyBoolean())).willReturn(ACCESS_TOKEN);

            AuthResult result = change(PASSWORD, NEW_PASSWORD);

            assertThat(passwordEncoder.matches(NEW_PASSWORD, credential.getPasswordHash())).isTrue();
            assertThat(credential.isPasswordChangeRequired()).isFalse();
            assertThat(credential.getPasswordChangedAt()).isEqualTo(NOW);
            assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
            assertThat(result.response().passwordChangeRequired()).isFalse();
            verify(accessTokenIssuer).issue(user, false);
        }

        @Test
        @DisplayName("모든 Refresh Token을 폐기하고 새 계열의 Refresh Token을 발급한다")
        void revokesAllTokensAndIssuesNewFamily() {
            givenCredential();
            given(accessTokenIssuer.issue(any(User.class), anyBoolean())).willReturn(ACCESS_TOKEN);

            AuthResult result = change(PASSWORD, NEW_PASSWORD);

            verify(refreshTokenRepository).revokeAllByUserId(USER_ID, NOW);
            ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
            verify(refreshTokenRepository).save(captor.capture());
            assertThat(captor.getValue().getTokenHash()).isEqualTo(refreshTokenGenerator.hash(result.refreshToken()));
            assertThat(result.refreshTokenExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
        }

        @Test
        @DisplayName("ACTIVE 계정도 바꿀 수 있고 ACTIVE를 유지한다")
        void keepsActiveUser() {
            user.activate();
            givenCredential();
            given(accessTokenIssuer.issue(any(User.class), anyBoolean())).willReturn(ACCESS_TOKEN);

            change(PASSWORD, NEW_PASSWORD);

            assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        }

        @Test
        @DisplayName("현재 비밀번호가 틀리면 INVALID_CURRENT_PASSWORD이고 아무것도 바꾸지 않는다")
        void rejectsWrongCurrentPassword() {
            givenCredential();
            String originalHash = credential.getPasswordHash();

            Throwable thrown = catchThrowable(() -> change("WrongPassword1!", NEW_PASSWORD));

            assertErrorCode(thrown, UserAuthErrorCode.INVALID_CURRENT_PASSWORD);
            assertThat(credential.getPasswordHash()).isEqualTo(originalHash);
            verifyNoInteractions(refreshTokenRepository);
        }

        @Test
        @DisplayName("새 비밀번호가 규칙에 맞지 않으면 PASSWORD_POLICY_VIOLATION이고 아무것도 바꾸지 않는다")
        void rejectsPolicyViolation() {
            givenCredential();

            assertErrorCode(catchThrowable(() -> change(PASSWORD, "short1")), UserAuthErrorCode.PASSWORD_POLICY_VIOLATION);
            assertThat(credential.isPasswordChangeRequired()).isTrue();
            verifyNoInteractions(refreshTokenRepository);
        }

        @Test
        @DisplayName("72바이트를 넘는 현재 비밀번호는 비교하지 않고 INVALID_CURRENT_PASSWORD")
        void rejectsOverlongCurrentPassword() {
            givenCredential();

            assertErrorCode(catchThrowable(() -> change("a".repeat(73), NEW_PASSWORD)),
                    UserAuthErrorCode.INVALID_CURRENT_PASSWORD);
        }

        @Test
        @DisplayName("새 비밀번호가 현재와 같으면 PASSWORD_SAME_AS_CURRENT")
        void rejectsSamePassword() {
            givenCredential();

            assertErrorCode(catchThrowable(() -> change(PASSWORD, PASSWORD)), UserAuthErrorCode.PASSWORD_SAME_AS_CURRENT);
            verifyNoInteractions(refreshTokenRepository);
        }

        @Test
        @DisplayName("비활성 계정은 비밀번호를 확인하지 않고 ACCOUNT_INACTIVE")
        void rejectsInactiveUser() {
            user.deactivate();

            assertErrorCode(catchThrowable(() -> change(PASSWORD, NEW_PASSWORD)), UserErrorCode.ACCOUNT_INACTIVE);
            verifyNoInteractions(userCredentialRepository, refreshTokenRepository);
        }
    }
}
