package com.preber.erpuser.user.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.jayway.jsonpath.JsonPath;
import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import com.preber.erpuser.auth.api.cookie.RefreshTokenCookieFactory;
import com.preber.erpuser.auth.domain.UserCredential;
import com.preber.erpuser.auth.domain.repository.UserCredentialRepository;
import com.preber.erpuser.user.domain.Role;
import com.preber.erpuser.user.domain.User;
import com.preber.erpuser.user.domain.repository.UserRepository;
import com.preber.erpuser.user.infra.warehouse.InventoryResponse;
import com.preber.erpuser.user.infra.warehouse.InventoryWarehouse;
import com.preber.erpuser.user.infra.warehouse.InventoryWarehouseClient;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 관리자 사용자 관리 흐름을 실제 DB(Testcontainers PostgreSQL), 실제 보안 필터, 실제 로그인 토큰으로 확인하는 통합 테스트
 * Inventory만 Feign 클라이언트를 mock으로 바꾸고, 창고 검증(BranchWarehouseVerifier)부터는 실제 코드를 쓴다.
 * 단위 테스트로는 볼 수 없는 것: 트랜잭션 커밋, 벌크 UPDATE 뒤 상태 반영, 토큰 폐기가 실제 재발급을 막는지, 로그인과의 연결
 * 시드 ADMIN의 초기 비밀번호는 팀에만 공유하므로 쓰지 않고, 테스트용 ADMIN을 만들고 지운다.
 */
@ActiveProfiles("test")
@EnablePostgresTestContainer
@SpringBootTest
@AutoConfigureMockMvc
class AdminUserApiIntegrationTest {

    private static final String ADMIN_USERS_PATH = "/api/v1/admin/users";
    private static final String LOGIN_PATH = "/api/v1/auth/login";
    private static final String REFRESH_PATH = "/api/v1/auth/refresh";
    // 테스트가 만드는 사번은 모두 이 접두사로 시작해 정리할 때 한 번에 지운다.
    private static final String EMPLOYEE_NUMBER_PREFIX = "ITADM";
    private static final String ADMIN_EMPLOYEE_NUMBER = "ITADM001";
    private static final String NEW_EMPLOYEE_NUMBER = "ITADM002";
    private static final String ADMIN_PASSWORD = "Password1!";
    private static final Long GANGNAM = 102L;

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserCredentialRepository userCredentialRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private InventoryWarehouseClient inventoryWarehouseClient;

    private Long adminId;
    private String adminToken;

    @BeforeEach
    void setUp() {
        // 비밀번호 변경이 필요한 토큰은 관리자 API를 쓸 수 없으므로, 비밀번호를 바꾼 ACTIVE 관리자로 만든다.
        User admin = User.builder()
                .employeeNumber(ADMIN_EMPLOYEE_NUMBER)
                .name("통합관리자")
                .role(Role.ADMIN)
                .warehouseName("본사")
                .build();
        admin.activate();
        adminId = userRepository.save(admin).getId();
        UserCredential credential = UserCredential.builder()
                .userId(adminId)
                .passwordHash(passwordEncoder.encode(ADMIN_PASSWORD))
                .build();
        credential.changePassword(credential.getPasswordHash(), Instant.now());
        userCredentialRepository.save(credential);
        adminToken = accessTokenFrom(login(ADMIN_EMPLOYEE_NUMBER, ADMIN_PASSWORD, "ADMIN"));

        given(inventoryWarehouseClient.getWarehouse(GANGNAM)).willReturn(
                new InventoryResponse<>(200, "OK", new InventoryWarehouse(GANGNAM, "강남 지점", "BRANCH", true)));
    }

    // MockMvc 요청은 각자 커밋되므로 테스트 트랜잭션 롤백 대신 직접 지운다.
    // 관리자가 등록한 사용자가 created_by_user_id로 관리자를 참조하므로 등록된 사용자부터 지운다.
    @AfterEach
    void tearDown() {
        String ids = "SELECT id FROM users WHERE employee_number LIKE '" + EMPLOYEE_NUMBER_PREFIX + "%'";
        jdbcTemplate.update("DELETE FROM refresh_tokens WHERE user_id IN (" + ids + ")");
        jdbcTemplate.update("DELETE FROM login_histories WHERE user_id IN (" + ids + ")");
        jdbcTemplate.update("DELETE FROM user_credentials WHERE user_id IN (" + ids + ")");
        jdbcTemplate.update("DELETE FROM users WHERE employee_number LIKE ? AND created_by_user_id IS NOT NULL",
                EMPLOYEE_NUMBER_PREFIX + "%");
        jdbcTemplate.update("DELETE FROM users WHERE employee_number LIKE ?", EMPLOYEE_NUMBER_PREFIX + "%");
    }

    private MvcTestResult login(String employeeNumber, String password, String affiliation) {
        return mvc.post().uri(LOGIN_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"employeeNumber": "%s", "password": "%s", "affiliation": "%s"}
                        """.formatted(employeeNumber, password, affiliation))
                .exchange();
    }

    // 테스트가 등록하는 사용자는 지점 역할이므로 지점 소속으로 로그인한다.
    private MvcTestResult loginAsBranch(String password) {
        return login(NEW_EMPLOYEE_NUMBER, password, "BRANCH");
    }

    private String bearer() {
        return "Bearer " + adminToken;
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    private static <T> T read(MvcTestResult result, String path) {
        return JsonPath.read(body(result), path);
    }

    private static String accessTokenFrom(MvcTestResult result) {
        assertThat(result).hasStatusOk();
        return read(result, "$.data.accessToken");
    }

    // Set-Cookie: refreshToken=<값>; Path=...; 에서 값만 꺼낸다.
    private static String refreshTokenFrom(MvcTestResult result) {
        String setCookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookie).startsWith(RefreshTokenCookieFactory.COOKIE_NAME + "=");
        return setCookie.substring(setCookie.indexOf('=') + 1, setCookie.indexOf(';'));
    }

    private MvcTestResult refresh(String refreshToken) {
        return mvc.post().uri(REFRESH_PATH)
                .cookie(new Cookie(RefreshTokenCookieFactory.COOKIE_NAME, refreshToken))
                .exchange();
    }

    private MvcTestResult adminPost(String path, Object... uriVariables) {
        return mvc.post().uri(ADMIN_USERS_PATH + path, uriVariables)
                .header(HttpHeaders.AUTHORIZATION, bearer())
                .exchange();
    }

    private MvcTestResult adminGet(String path, Object... uriVariables) {
        return mvc.get().uri(ADMIN_USERS_PATH + path, uriVariables)
                .header(HttpHeaders.AUTHORIZATION, bearer())
                .exchange();
    }

    private MvcTestResult adminSend(MockMvcTester.MockMvcRequestBuilder request, String json) {
        return request.header(HttpHeaders.AUTHORIZATION, bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json)
                .exchange();
    }

    private static void assertErrorCode(MvcTestResult result, HttpStatus status, String code) {
        assertThat(result).hasStatus(status);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo(code);
    }

    // 지점 사용자를 등록하고 사용자 ID와 임시 비밀번호를 돌려준다.
    private CreatedUser createBranchUser() {
        MvcTestResult result = adminSend(mvc.post().uri(ADMIN_USERS_PATH), """
                {"employeeNumber": "%s", "name": "통합직원", "role": "BRANCH_STAFF", "warehouseId": %d}
                """.formatted(NEW_EMPLOYEE_NUMBER, GANGNAM));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        Integer id = read(result, "$.data.id");
        return new CreatedUser(id.longValue(), read(result, "$.data.temporaryPassword"));
    }

    private record CreatedUser(Long id, String temporaryPassword) {
    }

    @Test
    @DisplayName("등록하면 PENDING, 창고명 스냅샷, 등록자로 저장되고 임시 비밀번호로 로그인할 수 있다")
    void createdUserCanLoginWithTemporaryPassword() {
        CreatedUser created = createBranchUser();

        MvcTestResult detail = adminGet("/{userId}", created.id());
        assertThat(detail).hasStatusOk();
        assertThat(detail).bodyJson().extractingPath("$.data.status").isEqualTo("PENDING");
        assertThat(detail).bodyJson().extractingPath("$.data.warehouseName").isEqualTo("강남 지점");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT created_by_user_id FROM users WHERE id = ?", Long.class, created.id())).isEqualTo(adminId);

        MvcTestResult login = loginAsBranch(created.temporaryPassword());
        assertThat(login).hasStatusOk();
        assertThat(login).bodyJson().extractingPath("$.data.passwordChangeRequired").isEqualTo(true);

        MvcTestResult histories = adminGet("/{userId}/login-histories", created.id());
        assertThat(histories).hasStatusOk();
        assertThat(histories).bodyJson().extractingPath("$.data.length()").isEqualTo(1);
    }

    @Test
    @DisplayName("같은 사번을 다시 등록하면 409 DUPLICATE_EMPLOYEE_NUMBER")
    void rejectsDuplicateEmployeeNumber() {
        createBranchUser();

        MvcTestResult result = adminSend(mvc.post().uri(ADMIN_USERS_PATH), """
                {"employeeNumber": "%s", "name": "중복", "role": "HQ_STAFF"}
                """.formatted(NEW_EMPLOYEE_NUMBER));

        assertErrorCode(result, HttpStatus.CONFLICT, "DUPLICATE_EMPLOYEE_NUMBER");
    }

    @Test
    @DisplayName("목록에서 사번으로 찾고, 지점에서 본사 역할로 수정하면 소속이 '본사'로 바뀐다")
    void searchesAndUpdates() {
        CreatedUser created = createBranchUser();

        MvcTestResult list = mvc.get().uri(ADMIN_USERS_PATH)
                .header(HttpHeaders.AUTHORIZATION, bearer())
                .param("keyword", "itadm00")
                .param("sort", "employeeNumber,asc")
                .exchange();
        assertThat(list).hasStatusOk();
        assertThat(list).bodyJson().extractingPath("$.data.content[*].employeeNumber")
                .asArray().containsExactly(ADMIN_EMPLOYEE_NUMBER, NEW_EMPLOYEE_NUMBER);

        MvcTestResult updated = adminSend(mvc.patch().uri(ADMIN_USERS_PATH + "/{userId}", created.id()), """
                {"role": "HQ_MANAGER", "position": "과장"}
                """);
        assertThat(updated).hasStatusOk();
        assertThat(updated).bodyJson().extractingPath("$.data.tenancyType").isEqualTo("HQ");
        assertThat(updated).bodyJson().extractingPath("$.data.warehouseId").isNull();
        assertThat(updated).bodyJson().extractingPath("$.data.warehouseName").isEqualTo("본사");
        assertThat(updated).bodyJson().extractingPath("$.data.position").isEqualTo("과장");
    }

    @Test
    @DisplayName("비밀번호를 초기화하면 이전 비밀번호와 Refresh Token은 쓸 수 없고 새 임시 비밀번호로 로그인한다")
    void resetPasswordRevokesTokensAndOldPassword() {
        CreatedUser created = createBranchUser();
        String refreshToken = refreshTokenFrom(loginAsBranch(created.temporaryPassword()));

        MvcTestResult reset = adminPost("/{userId}/reset-password", created.id());
        assertThat(reset).hasStatusOk();
        assertThat(reset).bodyJson().extractingPath("$.data.status").isEqualTo("PENDING");
        String newPassword = read(reset, "$.data.temporaryPassword");

        assertErrorCode(refresh(refreshToken), HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN");
        assertErrorCode(loginAsBranch(created.temporaryPassword()), HttpStatus.UNAUTHORIZED,
                "INVALID_CREDENTIALS");
        assertThat(loginAsBranch(newPassword)).hasStatusOk();
    }

    @Test
    @DisplayName("비활성화하면 로그인과 재발급이 막히고, 다시 활성화하면 로그인할 수 있다")
    void deactivateBlocksLoginAndActivateRestores() {
        CreatedUser created = createBranchUser();
        String refreshToken = refreshTokenFrom(loginAsBranch(created.temporaryPassword()));

        MvcTestResult deactivated = adminPost("/{userId}/deactivate", created.id());
        assertThat(deactivated).hasStatusOk();
        assertThat(deactivated).bodyJson().extractingPath("$.data.status").isEqualTo("INACTIVE");
        assertErrorCode(loginAsBranch(created.temporaryPassword()), HttpStatus.FORBIDDEN,
                "ACCOUNT_INACTIVE");
        assertThat(refresh(refreshToken)).hasStatus(HttpStatus.UNAUTHORIZED);
        assertErrorCode(adminPost("/{userId}/deactivate", created.id()), HttpStatus.CONFLICT, "INVALID_STATUS");

        MvcTestResult activated = adminPost("/{userId}/activate", created.id());
        assertThat(activated).hasStatusOk();
        assertThat(activated).bodyJson().extractingPath("$.data.status").isEqualTo("PENDING");
        assertThat(loginAsBranch(created.temporaryPassword())).hasStatusOk();
    }

    @Test
    @DisplayName("관리자는 자기 자신을 비활성화하거나 비밀번호를 초기화할 수 없다")
    void rejectsSelfActions() {
        assertErrorCode(adminPost("/{userId}/deactivate", adminId), HttpStatus.CONFLICT, "CANNOT_DEACTIVATE_SELF");
        assertErrorCode(adminPost("/{userId}/reset-password", adminId), HttpStatus.CONFLICT, "CANNOT_RESET_SELF");
    }

    @Test
    @DisplayName("본사 역할 토큰으로는 관리자 API를 호출할 수 없다")
    void rejectsNonAdminToken() {
        CreatedUser created = createBranchUser();
        String staffToken = accessTokenFrom(loginAsBranch(created.temporaryPassword()));

        MvcTestResult result = mvc.get().uri(ADMIN_USERS_PATH)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + staffToken)
                .exchange();

        assertErrorCode(result, HttpStatus.FORBIDDEN, "ACCESS_DENIED");
    }
}
