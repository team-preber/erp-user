package com.preber.erpuser.auth.api;

import static com.preber.erpuser.user.domain.fixture.UserFixture.branchStaff;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willAnswer;

import com.jayway.jsonpath.JsonPath;
import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import com.preber.erpuser.auth.api.cookie.RefreshTokenCookieFactory;
import com.preber.erpuser.auth.application.service.AuthService;
import com.preber.erpuser.auth.domain.UserCredential;
import com.preber.erpuser.auth.domain.repository.UserCredentialRepository;
import com.preber.erpuser.auth.exception.UserAuthException;
import com.preber.erpuser.user.domain.User;
import com.preber.erpuser.user.domain.repository.UserRepository;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 로그인 -> 재발급 -> 로그아웃을 실제 DB(Testcontainers PostgreSQL)까지 거쳐 확인하는 통합 테스트
 * 단위 테스트로는 볼 수 없는 것: 트랜잭션 커밋, 롤백(특히 재사용 감지 후 계열 폐기가 남는지),
 * 조건부 UPDATE, 쿠키 왕복, 보안 필터 체인
 * 시드 ADMIN 의 초기 비밀번호는 팀에만 공유하므로 쓰지 않고, 테스트마다 사용자를 만들고 지운다.
 */
@ActiveProfiles("test")
@EnablePostgresTestContainer
@SpringBootTest
@AutoConfigureMockMvc
class AuthApiIntegrationTest {

    private static final String LOGIN_PATH = "/api/v1/auth/login";
    private static final String REFRESH_PATH = "/api/v1/auth/refresh";
    private static final String LOGOUT_PATH = "/api/v1/auth/logout";
    private static final String EMPLOYEE_NUMBER = "IT-AUTH-001";
    private static final String PASSWORD = "Password1!";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserCredentialRepository userCredentialRepository;

    // 비밀번호를 비교하는 시점에 끼어들기 위해 실제 인코더를 감싼다. 테스트마다 초기화된다.
    @MockitoSpyBean
    private PasswordEncoder passwordEncoder;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JwtDecoder jwtDecoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Long userId;

    @BeforeEach
    void setUp() {
        User user = userRepository.save(branchStaff(EMPLOYEE_NUMBER, 10L));
        userId = user.getId();
        userCredentialRepository.save(UserCredential.builder()
                .userId(userId)
                .passwordHash(passwordEncoder.encode(PASSWORD))
                .build());
    }

    // MockMvc 요청은 각자 커밋되므로 테스트 트랜잭션 롤백 대신 직접 지운다.
    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM refresh_tokens WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM login_histories WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM user_credentials WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
    }

    private MvcTestResult login(String password) {
        return mvc.post().uri(LOGIN_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"employeeNumber": "%s", "password": "%s", "affiliation": "BRANCH"}
                        """.formatted(EMPLOYEE_NUMBER, password))
                .exchange();
    }

    private MvcTestResult refresh(String refreshToken) {
        return mvc.post().uri(REFRESH_PATH).cookie(refreshCookie(refreshToken)).exchange();
    }

    private static Cookie refreshCookie(String refreshToken) {
        return new Cookie(RefreshTokenCookieFactory.COOKIE_NAME, refreshToken);
    }

    // Set-Cookie: refreshToken=<값>; Path=...; 에서 값만 꺼낸다.
    private static String refreshTokenFrom(MvcTestResult result) {
        String setCookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookie).startsWith(RefreshTokenCookieFactory.COOKIE_NAME + "=");
        return setCookie.substring(setCookie.indexOf('=') + 1, setCookie.indexOf(';'));
    }

    private static String accessTokenFrom(MvcTestResult result) {
        String body = new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        return JsonPath.read(body, "$.data.accessToken");
    }

    private String loginAndGetRefreshToken() {
        MvcTestResult result = login(PASSWORD);
        assertThat(result).hasStatusOk();
        return refreshTokenFrom(result);
    }

    private List<Map<String, Object>> refreshTokenRows() {
        return jdbcTemplate.queryForList(
                "SELECT family_id, used_at, revoked_at FROM refresh_tokens WHERE user_id = ? ORDER BY id", userId);
    }

    // 다른 요청이 1분 전에 이 계열의 토큰을 썼던 상황을 만든다(유예 10초 밖).
    private void moveUsedAtOutOfGrace() {
        jdbcTemplate.update(
                "UPDATE refresh_tokens SET used_at = used_at - INTERVAL '1 minute' WHERE user_id = ? AND used_at IS NOT NULL",
                userId);
    }

    private static void assertErrorCode(MvcTestResult result, HttpStatus status, String code) {
        assertThat(result).hasStatus(status);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo(code);
    }

    @Nested
    @DisplayName("로그인")
    class Login {

        @Test
        @DisplayName("리소스 서버 검증을 통과하는 access token 과 refresh 쿠키를 내려주고, 로그인 기록을 남긴다")
        void issuesTokensAndRecordsLogin() {
            MvcTestResult result = login(PASSWORD);

            assertThat(result).hasStatusOk();
            Jwt jwt = jwtDecoder.decode(accessTokenFrom(result));
            assertThat(jwt.getSubject()).isEqualTo(String.valueOf(userId));
            assertThat(jwt.getClaimAsString("role")).isEqualTo("BRANCH_STAFF");

            assertThat(refreshTokenFrom(result)).isNotBlank();
            assertThat(refreshTokenRows()).hasSize(1);
            Integer histories = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM login_histories WHERE user_id = ?", Integer.class, userId);
            assertThat(histories).isEqualTo(1);
        }

        @Test
        @DisplayName("지점 계정이 본사를 고르면 401 AFFILIATION_MISMATCH 이고 토큰, 로그인 기록, 마지막 로그인 시각을 남기지 않는다")
        void rejectsAffiliationMismatch() {
            MvcTestResult result = mvc.post().uri(LOGIN_PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"employeeNumber": "%s", "password": "%s", "affiliation": "HQ"}
                            """.formatted(EMPLOYEE_NUMBER, PASSWORD))
                    .exchange();

            assertErrorCode(result, HttpStatus.UNAUTHORIZED, "AFFILIATION_MISMATCH");
            assertThat(result.getResponse().getHeader(HttpHeaders.SET_COOKIE)).isNull();
            assertThat(refreshTokenRows()).isEmpty();
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM login_histories WHERE user_id = ?", Integer.class, userId)).isZero();
            assertThat(userRepository.findById(userId).orElseThrow().getLastLoginAt()).isNull();
        }

        @Test
        @DisplayName("비밀번호가 틀리면 401 INVALID_CREDENTIALS 이고 토큰을 만들지 않는다")
        void rejectsWrongPassword() {
            MvcTestResult result = login("WrongPassword1!");

            assertErrorCode(result, HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS");
            assertThat(refreshTokenRows()).isEmpty();
        }
    }

    @Nested
    @DisplayName("로그인 중 비밀번호를 비교하는 동안")
    class LoginDuringPasswordCheck {

        // 비밀번호 비교는 그대로 하고, 끝나기 직전에 action을 실행한다.
        private void whileCheckingPassword(Runnable action) {
            willAnswer(invocation -> {
                Object matched = invocation.callRealMethod();
                action.run();
                return matched;
            }).given(passwordEncoder).matches(any(), any());
        }

        private void assertNoLoginSaved() {
            assertThat(refreshTokenRows()).isEmpty();
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM login_histories WHERE user_id = ?", Integer.class, userId)).isZero();
            assertThat(userRepository.findById(userId).orElseThrow().getLastLoginAt()).isNull();
        }

        @Test
        @DisplayName("트랜잭션과 DB 커넥션을 잡고 있지 않는다")
        void holdsNoConnection() throws SQLException {
            HikariPoolMXBean pool = dataSource.unwrap(HikariDataSource.class).getHikariPoolMXBean();
            AtomicBoolean transactionActive = new AtomicBoolean(true);
            AtomicInteger activeConnections = new AtomicInteger(-1);
            whileCheckingPassword(() -> {
                transactionActive.set(TransactionSynchronizationManager.isActualTransactionActive());
                activeConnections.set(pool.getActiveConnections());
            });

            assertThat(login(PASSWORD)).hasStatusOk();

            assertThat(transactionActive).isFalse();
            assertThat(activeConnections).hasValue(0);
        }

        @Test
        @DisplayName("비밀번호가 바뀌면 401 INVALID_CREDENTIALS 이고 아무것도 저장하지 않는다")
        void rejectsWhenPasswordChanged() {
            String newHash = passwordEncoder.encode("NewPassword1!");
            whileCheckingPassword(() -> jdbcTemplate.update(
                    "UPDATE user_credentials SET password_hash = ? WHERE user_id = ?", newHash, userId));

            MvcTestResult result = login(PASSWORD);

            assertErrorCode(result, HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS");
            assertNoLoginSaved();
        }

        @Test
        @DisplayName("계정이 비활성화되면 403 ACCOUNT_INACTIVE 이고, 비활성 상태가 그대로 남는다")
        void rejectsWhenDeactivated() {
            whileCheckingPassword(() -> jdbcTemplate.update(
                    "UPDATE users SET status = 'INACTIVE' WHERE id = ?", userId));

            MvcTestResult result = login(PASSWORD);

            assertErrorCode(result, HttpStatus.FORBIDDEN, "ACCOUNT_INACTIVE");
            assertNoLoginSaved();
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT status FROM users WHERE id = ?", String.class, userId)).isEqualTo("INACTIVE");
        }
    }

    @Nested
    @DisplayName("재발급")
    class Refresh {

        @Test
        @DisplayName("새 refresh token 을 같은 계열로 발급하고, 쓴 토큰은 사용 처리한다")
        void rotatesWithinSameFamily() {
            String first = loginAndGetRefreshToken();

            MvcTestResult result = refresh(first);

            assertThat(result).hasStatusOk();
            assertThat(refreshTokenFrom(result)).isNotEqualTo(first);
            List<Map<String, Object>> rows = refreshTokenRows();
            assertThat(rows).hasSize(2);
            assertThat(rows.get(0).get("used_at")).isNotNull();
            assertThat(rows.get(1).get("used_at")).isNull();
            assertThat(rows.get(1).get("family_id")).isEqualTo(rows.get(0).get("family_id"));
        }

        @Test
        @DisplayName("만료, 위조된 access token 이 Authorization 헤더에 있어도 재발급된다")
        void ignoresInvalidAccessTokenHeader() {
            String first = loginAndGetRefreshToken();

            MvcTestResult result = mvc.post().uri(REFRESH_PATH)
                    .cookie(refreshCookie(first))
                    .header(HttpHeaders.AUTHORIZATION, "Bearer invalid.access.token")
                    .exchange();

            assertThat(result).hasStatusOk();
        }

        @Test
        @DisplayName("유예 시간 안에 같은 토큰이 다시 오면 401 이지만 계열은 살아 있어 새 토큰은 계속 쓸 수 있다")
        void keepsFamilyWithinGrace() {
            String first = loginAndGetRefreshToken();
            String second = refreshTokenFrom(refresh(first));

            MvcTestResult duplicate = refresh(first);

            assertErrorCode(duplicate, HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN");
            assertThat(refreshTokenRows()).allSatisfy(row -> assertThat(row.get("revoked_at")).isNull());
            assertThat(refresh(second)).hasStatusOk();
        }

        @Test
        @DisplayName("유예가 지난 재사용이면 401 이고, 계열 폐기가 DB 에 남아 새 토큰도 쓸 수 없다")
        void revokesFamilyOnReuse() {
            String first = loginAndGetRefreshToken();
            String second = refreshTokenFrom(refresh(first));
            moveUsedAtOutOfGrace();

            MvcTestResult reuse = refresh(first);

            assertErrorCode(reuse, HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN");
            // 예외로 끝났어도 noRollbackFor 덕분에 폐기가 커밋됐는지 확인
            assertThat(refreshTokenRows()).allSatisfy(row -> assertThat(row.get("revoked_at")).isNotNull());
            assertErrorCode(refresh(second), HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN");
        }

        @Test
        @DisplayName("다른 로그인(다른 계열)의 토큰은 재사용 감지에 영향을 받지 않는다")
        void otherFamilyIsUnaffected() {
            String first = loginAndGetRefreshToken();
            String otherDevice = loginAndGetRefreshToken();
            refresh(first);
            moveUsedAtOutOfGrace();

            refresh(first);

            assertThat(refresh(otherDevice)).hasStatusOk();
        }

        @Test
        @DisplayName("비활성 계정이면 403 ACCOUNT_INACTIVE 이고, 계열 폐기가 DB 에 남는다")
        void revokesFamilyOfInactiveUser() {
            String first = loginAndGetRefreshToken();
            jdbcTemplate.update("UPDATE users SET status = 'INACTIVE' WHERE id = ?", userId);

            MvcTestResult result = refresh(first);

            assertErrorCode(result, HttpStatus.FORBIDDEN, "ACCOUNT_INACTIVE");
            assertThat(refreshTokenRows()).allSatisfy(row -> assertThat(row.get("revoked_at")).isNotNull());
        }

        @Test
        @DisplayName("같은 refresh token 으로 동시에 재발급하면 한 요청만 성공하고 계열은 유지된다")
        void allowsOnlyOneConcurrentRefresh() throws Exception {
            String first = loginAndGetRefreshToken();
            ExecutorService executor = Executors.newFixedThreadPool(2);
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);

            // 두 스레드가 모두 준비된 뒤 동시에 출발시킨다.
            Callable<Boolean> refreshTask = () -> {
                ready.countDown();
                start.await();
                try {
                    authService.refresh(first, "127.0.0.1", "integration-test");
                    return true;
                } catch (UserAuthException exception) {
                    return false;
                }
            };

            try {
                Future<Boolean> firstResult = executor.submit(refreshTask);
                Future<Boolean> secondResult = executor.submit(refreshTask);
                ready.await();
                start.countDown();

                assertThat(List.of(firstResult.get(10, SECONDS), secondResult.get(10, SECONDS)))
                        .containsExactlyInAnyOrder(true, false);
            } finally {
                executor.shutdownNow();
            }
            // 로그인 1개 + 성공한 재발급 1개. 늦은 요청은 유예 안이라 계열을 폐기하지 않는다.
            assertThat(refreshTokenRows()).hasSize(2)
                    .allSatisfy(row -> assertThat(row.get("revoked_at")).isNull());
        }
    }

    @Nested
    @DisplayName("로그아웃")
    class Logout {

        @Test
        @DisplayName("계열을 폐기하고 쿠키를 지우며, 이후 그 토큰으로는 재발급할 수 없다")
        void revokesFamilyAndExpiresCookie() {
            String refreshToken = loginAndGetRefreshToken();

            MvcTestResult result = mvc.post().uri(LOGOUT_PATH).cookie(refreshCookie(refreshToken)).exchange();

            assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
            assertThat(result.getResponse().getHeader(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");
            assertThat(refreshTokenRows()).allSatisfy(row -> assertThat(row.get("revoked_at")).isNotNull());
            assertErrorCode(refresh(refreshToken), HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN");
        }
    }

    @Nested
    @DisplayName("비밀번호 변경과 PENDING 접근 제한")
    class ChangePassword {

        private static final String PASSWORD_PATH = "/api/v1/auth/password";
        private static final String ME_PATH = "/api/v1/users/me";
        private static final String NEW_PASSWORD = "Parts2026!";

        private MvcTestResult getWithToken(String path, String accessToken) {
            return mvc.get().uri(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken).exchange();
        }

        private MvcTestResult changePassword(String accessToken, String currentPassword, String newPassword) {
            return mvc.patch().uri(PASSWORD_PATH)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"currentPassword": "%s", "newPassword": "%s"}
                            """.formatted(currentPassword, newPassword))
                    .exchange();
        }

        @Test
        @DisplayName("PENDING 토큰은 내 정보만 보고, 다른 API는 403 PASSWORD_CHANGE_REQUIRED")
        void restrictsPendingToken() {
            MvcTestResult login = login(PASSWORD);
            assertThat(login).bodyJson().extractingPath("$.data.passwordChangeRequired").isEqualTo(true);
            String accessToken = accessTokenFrom(login);

            MvcTestResult me = getWithToken(ME_PATH, accessToken);
            assertThat(me).hasStatusOk();
            assertThat(me).bodyJson().extractingPath("$.data.status").isEqualTo("PENDING");
            assertErrorCode(getWithToken(ME_PATH + "/login-histories", accessToken),
                    HttpStatus.FORBIDDEN, "PASSWORD_CHANGE_REQUIRED");
        }

        @Test
        @DisplayName("비밀번호를 바꾸면 ACTIVE가 되고, 이전 refresh token은 폐기되며, 새 토큰으로 모든 API를 쓸 수 있다")
        void changesPasswordAndActivates() {
            MvcTestResult login = login(PASSWORD);
            String oldRefreshToken = refreshTokenFrom(login);

            MvcTestResult changed = changePassword(accessTokenFrom(login), PASSWORD, NEW_PASSWORD);

            assertThat(changed).hasStatusOk();
            assertThat(changed).bodyJson().extractingPath("$.data.passwordChangeRequired").isEqualTo(false);
            String newAccessToken = accessTokenFrom(changed);
            assertThat(jwtDecoder.decode(newAccessToken).getClaimAsBoolean("pwdChangeRequired")).isFalse();
            assertThat(getWithToken(ME_PATH, newAccessToken)).bodyJson().extractingPath("$.data.status").isEqualTo("ACTIVE");
            assertThat(getWithToken(ME_PATH + "/login-histories", newAccessToken)).hasStatusOk();

            assertErrorCode(refresh(oldRefreshToken), HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN");
            assertThat(refresh(refreshTokenFrom(changed))).hasStatusOk();
            assertErrorCode(login(PASSWORD), HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS");
            assertThat(login(NEW_PASSWORD)).hasStatusOk();
        }

        @Test
        @DisplayName("새 비밀번호가 규칙에 맞지 않으면 400 PASSWORD_POLICY_VIOLATION")
        void rejectsPolicyViolation() {
            String accessToken = accessTokenFrom(login(PASSWORD));

            assertErrorCode(changePassword(accessToken, PASSWORD, "onlyletters"),
                    HttpStatus.BAD_REQUEST, "PASSWORD_POLICY_VIOLATION");
        }

        @Test
        @DisplayName("현재 비밀번호가 틀리면 400 INVALID_CURRENT_PASSWORD이고 기존 비밀번호를 유지한다")
        void rejectsWrongCurrentPassword() {
            String accessToken = accessTokenFrom(login(PASSWORD));

            assertErrorCode(changePassword(accessToken, "WrongPassword1!", NEW_PASSWORD),
                    HttpStatus.BAD_REQUEST, "INVALID_CURRENT_PASSWORD");
            assertThat(login(PASSWORD)).hasStatusOk();
        }
    }
}
