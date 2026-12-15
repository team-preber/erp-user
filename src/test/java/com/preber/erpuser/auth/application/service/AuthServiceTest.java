package com.preber.erpuser.auth.application.service;

import static com.preber.erpuser.user.domain.fixture.UserFixture.branchStaffWithId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.preber.erpcommon.web.exception.BusinessException;
import com.preber.erpcommon.web.exception.ErrorCode;
import com.preber.erpuser.auth.api.dto.request.LoginRequest;
import com.preber.erpuser.auth.api.dto.response.LoginResponse;
import com.preber.erpuser.auth.application.dto.AuthResult;
import com.preber.erpuser.auth.domain.RefreshToken;
import com.preber.erpuser.auth.domain.UserCredential;
import com.preber.erpuser.auth.domain.repository.RefreshTokenRepository;
import com.preber.erpuser.auth.domain.repository.UserCredentialRepository;
import com.preber.erpuser.auth.exception.UserAuthErrorCode;
import com.preber.erpuser.auth.infra.token.AccessToken;
import com.preber.erpuser.auth.infra.token.AccessTokenIssuer;
import com.preber.erpuser.auth.infra.token.JwtProperties;
import com.preber.erpuser.auth.infra.token.RefreshTokenGenerator;
import com.preber.erpuser.user.domain.LoginHistory;
import com.preber.erpuser.user.domain.Role;
import com.preber.erpuser.user.domain.User;
import com.preber.erpuser.user.domain.repository.LoginHistoryRepository;
import com.preber.erpuser.user.domain.repository.UserRepository;
import com.preber.erpuser.user.exception.UserErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-15T01:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final JwtProperties PROPERTIES = new JwtProperties(
            "erp-auth", "erp-api", "test-key",
            new ClassPathResource("erp-security-test/test-private.pem"),
            new ClassPathResource("erp-security-test/test-public.pem"),
            Duration.ofMinutes(5), Duration.ofDays(7), Duration.ofSeconds(10));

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
                refreshTokenRepository, passwordEncoder, accessTokenIssuer, refreshTokenGenerator,
                PROPERTIES, FIXED_CLOCK);
        user = branchStaffWithId(USER_ID, EMPLOYEE_NUMBER, WAREHOUSE_ID);
    }

    private static LoginRequest loginRequest(String password) {
        return new LoginRequest(EMPLOYEE_NUMBER, password);
    }

    private void givenUserWithPassword(String rawPassword) {
        UserCredential credential = UserCredential.builder()
                .userId(USER_ID)
                .passwordHash(passwordEncoder.encode(rawPassword))
                .build();
        given(userRepository.findByEmployeeNumber(EMPLOYEE_NUMBER)).willReturn(Optional.of(user));
        given(userCredentialRepository.findById(USER_ID)).willReturn(Optional.of(credential));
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
            verify(refreshTokenRepository, org.mockito.Mockito.times(2)).save(captor.capture());
            assertThat(captor.getAllValues().get(0).getFamilyId())
                    .isNotEqualTo(captor.getAllValues().get(1).getFamilyId());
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
            verify(loginHistoryRepository, never()).save(any());
            verify(refreshTokenRepository, never()).save(any());
        }

        @Test
        @DisplayName("비밀번호가 맞아도 비활성 계정이면 ACCOUNT_INACTIVE")
        void rejectsInactiveUser() {
            givenUserWithPassword(PASSWORD);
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
    @DisplayName("요청 DTO")
    class Request {

        @Test
        @DisplayName("사번 앞뒤 공백은 지우고, toString에는 비밀번호를 남기지 않는다")
        void stripsEmployeeNumberAndMasksPassword() {
            LoginRequest request = new LoginRequest("  BR001 ", PASSWORD);

            assertThat(request.employeeNumber()).isEqualTo("BR001");
            assertThat(request.toString()).doesNotContain(PASSWORD);
        }
    }
}
