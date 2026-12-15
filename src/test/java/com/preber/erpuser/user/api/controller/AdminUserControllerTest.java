package com.preber.erpuser.user.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

import com.preber.erpcommon.security.autoconfigure.ErpSecurityAutoConfiguration;
import com.preber.erpcommon.security.testfixture.TestTokenFactory;
import com.preber.erpcommon.web.autoconfigure.ErpCommonWebAutoConfiguration;
import com.preber.erpcommon.web.response.PageResponse;
import com.preber.erpuser.global.security.BearerTokenResolverConfig;
import com.preber.erpuser.user.api.dto.request.CreateUserRequest;
import com.preber.erpuser.user.api.dto.request.UpdateUserRequest;
import com.preber.erpuser.user.api.dto.request.UserSearchRequest;
import com.preber.erpuser.user.api.dto.response.CreateUserResponse;
import com.preber.erpuser.user.api.dto.response.LoginHistoryResponse;
import com.preber.erpuser.user.api.dto.response.ResetPasswordResponse;
import com.preber.erpuser.user.api.dto.response.UserDetailResponse;
import com.preber.erpuser.user.api.dto.response.UserStatusResponse;
import com.preber.erpuser.user.application.service.AdminUserService;
import com.preber.erpuser.user.domain.Role;
import com.preber.erpuser.user.domain.TenancyType;
import com.preber.erpuser.user.domain.UserStatus;
import com.preber.erpuser.user.exception.UserErrorCode;
import com.preber.erpuser.user.exception.UserException;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 관리자 API의 요청 매핑, 입력 검증, 인가(401, 403)를 실제 보안 설정으로 확인한다.
 * 업무 규칙은 AdminUserServiceTest가 맡고, 여기서는 서비스를 mock으로 둔다.
 */
@WebMvcTest(AdminUserController.class)
@ImportAutoConfiguration({ErpCommonWebAutoConfiguration.class, ErpSecurityAutoConfiguration.class})
@Import(BearerTokenResolverConfig.class)
@ActiveProfiles("test")
class AdminUserControllerTest {

    private static final String BASE_PATH = "/api/v1/admin/users";
    private static final TestTokenFactory TOKENS = TestTokenFactory.fromTestKeys();
    private static final Long ADMIN_ID = 1L;
    private static final Long USER_ID = 31L;

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private AdminUserService adminUserService;

    private static String bearer(String role) {
        return "Bearer " + TOKENS.validToken(String.valueOf(ADMIN_ID), role);
    }

    private static MockMvcRequestBuilder asAdmin(MockMvcRequestBuilder request) {
        return request.header(HttpHeaders.AUTHORIZATION, bearer("ADMIN"));
    }

    private static UserDetailResponse detail() {
        Instant at = Instant.parse("2026-12-10T01:00:00Z");
        return new UserDetailResponse(USER_ID, "BR014", "이직원", "과장", Role.BRANCH_MANAGER, TenancyType.BRANCH,
                102L, "강남 지점", UserStatus.ACTIVE, at, at, null, null);
    }

    private static void assertErrorCode(MvcTestResult result, HttpStatus status, String code) {
        assertThat(result).hasStatus(status);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo(code);
    }

    @Nested
    @DisplayName("인가")
    class Authorization {

        @Test
        @DisplayName("토큰이 없으면 401 UNAUTHORIZED")
        void rejectsWithoutToken() {
            assertErrorCode(mvc.get().uri(BASE_PATH).exchange(), HttpStatus.UNAUTHORIZED, "UNAUTHORIZED");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"HQ_MANAGER", "HQ_STAFF", "BRANCH_MANAGER", "BRANCH_STAFF"})
        @DisplayName("ADMIN이 아니면 403 ACCESS_DENIED이고 서비스를 부르지 않는다")
        void rejectsNonAdmin(String role) {
            MvcTestResult result = mvc.post().uri(BASE_PATH + "/{userId}/deactivate", USER_ID)
                    .header(HttpHeaders.AUTHORIZATION, bearer(role))
                    .exchange();

            assertErrorCode(result, HttpStatus.FORBIDDEN, "ACCESS_DENIED");
            then(adminUserService).shouldHaveNoInteractions();
        }
    }

    @Nested
    @DisplayName("US-03 사용자 목록")
    class Search {

        @Test
        @DisplayName("쿼리 파라미터를 검색 조건으로 넘기고 페이지 응답을 돌려준다")
        void searches() {
            given(adminUserService.search(any())).willReturn(PageResponse.from(new PageImpl<>(List.of(), PageRequest.of(1, 20), 21)));

            MvcTestResult result = asAdmin(mvc.get().uri(BASE_PATH)
                    .param("keyword", "BR")
                    .param("role", "BRANCH_STAFF")
                    .param("tenancyType", "BRANCH")
                    .param("warehouseId", "102")
                    .param("status", "ACTIVE")
                    .param("page", "1")
                    .param("size", "20")
                    .param("sort", "name,asc"))
                    .exchange();

            assertThat(result).hasStatusOk();
            assertThat(result).bodyJson().extractingPath("$.data.totalElements").isEqualTo(21);
            ArgumentCaptor<UserSearchRequest> request = ArgumentCaptor.forClass(UserSearchRequest.class);
            then(adminUserService).should().search(request.capture());
            assertThat(request.getValue()).isEqualTo(new UserSearchRequest("BR", Role.BRANCH_STAFF, TenancyType.BRANCH,
                    102L, UserStatus.ACTIVE, 1, 20, "name,asc"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"size=51", "size=0", "page=-1", "warehouseId=0", "role=UNKNOWN"})
        @DisplayName("검색 조건 형식이 잘못되면 400 INVALID_INPUT_VALUE")
        void rejectsInvalidQuery(String query) {
            String[] pair = query.split("=");

            MvcTestResult result = asAdmin(mvc.get().uri(BASE_PATH).param(pair[0], pair[1])).exchange();

            assertErrorCode(result, HttpStatus.BAD_REQUEST, "INVALID_INPUT_VALUE");
            then(adminUserService).shouldHaveNoInteractions();
        }
    }

    @Nested
    @DisplayName("US-04 사용자 등록")
    class Create {

        @Test
        @DisplayName("201과 임시 비밀번호를 돌려주고, 토큰 sub를 요청자 ID로 넘긴다")
        void creates() {
            given(adminUserService.create(any(), eq(ADMIN_ID))).willReturn(new CreateUserResponse(13L, "BR002", "박지점",
                    null, Role.BRANCH_STAFF, TenancyType.BRANCH, 102L, "강남 지점", UserStatus.PENDING, "Xa7k2Pq9Lm3T",
                    Instant.parse("2026-12-10T01:00:00Z")));

            MvcTestResult result = asAdmin(mvc.post().uri(BASE_PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"employeeNumber":"BR002","name":"박지점","role":"BRANCH_STAFF","warehouseId":102}
                            """))
                    .exchange();

            assertThat(result).hasStatus(HttpStatus.CREATED);
            assertThat(result).bodyJson().extractingPath("$.data.temporaryPassword").isEqualTo("Xa7k2Pq9Lm3T");
            then(adminUserService).should().create(
                    eq(new CreateUserRequest("BR002", "박지점", Role.BRANCH_STAFF, 102L, null)), eq(ADMIN_ID));
        }

        @Test
        @DisplayName("필수 값이 없으면 400 INVALID_INPUT_VALUE")
        void rejectsMissingFields() {
            MvcTestResult result = asAdmin(mvc.post().uri(BASE_PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"박지점\"}"))
                    .exchange();

            assertErrorCode(result, HttpStatus.BAD_REQUEST, "INVALID_INPUT_VALUE");
            then(adminUserService).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("서비스의 업무 오류를 오류 코드로 응답한다")
        void mapsBusinessError() {
            given(adminUserService.create(any(), any()))
                    .willThrow(new UserException(UserErrorCode.DUPLICATE_EMPLOYEE_NUMBER));

            MvcTestResult result = asAdmin(mvc.post().uri(BASE_PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"employeeNumber":"HQ002","name":"김본사","role":"HQ_STAFF"}
                            """))
                    .exchange();

            assertErrorCode(result, HttpStatus.CONFLICT, "DUPLICATE_EMPLOYEE_NUMBER");
        }
    }

    @Nested
    @DisplayName("US-05 사용자 상세")
    class GetUser {

        @Test
        @DisplayName("상세를 돌려준다")
        void returnsDetail() {
            given(adminUserService.getUser(USER_ID)).willReturn(detail());

            MvcTestResult result = asAdmin(mvc.get().uri(BASE_PATH + "/{userId}", USER_ID)).exchange();

            assertThat(result).hasStatusOk();
            assertThat(result).bodyJson().extractingPath("$.data.employeeNumber").isEqualTo("BR014");
        }

        @Test
        @DisplayName("사용자가 없으면 404 USER_NOT_FOUND")
        void rejectsUnknownUser() {
            given(adminUserService.getUser(USER_ID)).willThrow(new UserException(UserErrorCode.USER_NOT_FOUND));

            assertErrorCode(asAdmin(mvc.get().uri(BASE_PATH + "/{userId}", USER_ID)).exchange(),
                    HttpStatus.NOT_FOUND, "USER_NOT_FOUND");
        }
    }

    @Nested
    @DisplayName("US-06 사용자 로그인 기록")
    class GetLoginHistories {

        private static final String PATH = BASE_PATH + "/{userId}/login-histories";

        @Test
        @DisplayName("size를 넘기고 기록 배열을 돌려준다")
        void returnsHistories() {
            given(adminUserService.getLoginHistories(USER_ID, 20)).willReturn(List.of(
                    new LoginHistoryResponse(Instant.parse("2026-12-09T23:55:00Z"), "203.0.113.10", "Mozilla/5.0")));

            MvcTestResult result = asAdmin(mvc.get().uri(PATH, USER_ID).param("size", "20")).exchange();

            assertThat(result).hasStatusOk();
            assertThat(result).bodyJson().extractingPath("$.data[0].ipAddress").isEqualTo("203.0.113.10");
        }

        @Test
        @DisplayName("size를 생략하면 null로 넘겨 서비스 기본값(5)을 쓴다")
        void passesNullSize() {
            given(adminUserService.getLoginHistories(USER_ID, null)).willReturn(List.of());

            assertThat(asAdmin(mvc.get().uri(PATH, USER_ID)).exchange()).hasStatusOk();
            then(adminUserService).should().getLoginHistories(USER_ID, null);
        }

        @ParameterizedTest(name = "size={0}")
        @ValueSource(strings = {"0", "21", "abc"})
        @DisplayName("size가 1~20 정수가 아니면 400 INVALID_INPUT_VALUE")
        void rejectsInvalidSize(String size) {
            MvcTestResult result = asAdmin(mvc.get().uri(PATH, USER_ID).param("size", size)).exchange();

            assertErrorCode(result, HttpStatus.BAD_REQUEST, "INVALID_INPUT_VALUE");
            then(adminUserService).shouldHaveNoInteractions();
        }
    }

    @Nested
    @DisplayName("US-07 사용자 수정")
    class Update {

        @Test
        @DisplayName("보낸 필드만 담아 넘기고 상세를 돌려준다")
        void updates() {
            given(adminUserService.update(eq(USER_ID), any())).willReturn(detail());

            MvcTestResult result = asAdmin(mvc.patch().uri(BASE_PATH + "/{userId}", USER_ID)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"role":"BRANCH_MANAGER","position":"과장"}
                            """))
                    .exchange();

            assertThat(result).hasStatusOk();
            then(adminUserService).should().update(USER_ID, new UpdateUserRequest(null, Role.BRANCH_MANAGER, null, "과장"));
        }

        @Test
        @DisplayName("공백만 보낸 이름은 400 INVALID_INPUT_VALUE")
        void rejectsBlankName() {
            MvcTestResult result = asAdmin(mvc.patch().uri(BASE_PATH + "/{userId}", USER_ID)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"  \"}"))
                    .exchange();

            assertErrorCode(result, HttpStatus.BAD_REQUEST, "INVALID_INPUT_VALUE");
            then(adminUserService).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("마지막 활성 ADMIN이면 409 LAST_ADMIN")
        void mapsLastAdmin() {
            given(adminUserService.update(eq(USER_ID), any())).willThrow(new UserException(UserErrorCode.LAST_ADMIN));

            MvcTestResult result = asAdmin(mvc.patch().uri(BASE_PATH + "/{userId}", USER_ID)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"role\":\"HQ_STAFF\"}"))
                    .exchange();

            assertErrorCode(result, HttpStatus.CONFLICT, "LAST_ADMIN");
        }
    }

    @Nested
    @DisplayName("US-08 ~ US-10 상태 변경, 비밀번호 초기화")
    class StatusActions {

        @Test
        @DisplayName("비활성화는 토큰 sub를 요청자 ID로 넘긴다")
        void deactivates() {
            given(adminUserService.deactivate(USER_ID, ADMIN_ID)).willReturn(new UserStatusResponse(USER_ID, UserStatus.INACTIVE));

            MvcTestResult result = asAdmin(mvc.post().uri(BASE_PATH + "/{userId}/deactivate", USER_ID)).exchange();

            assertThat(result).hasStatusOk();
            assertThat(result).bodyJson().extractingPath("$.data.status").isEqualTo("INACTIVE");
        }

        @Test
        @DisplayName("자기 자신을 비활성화하면 409 CANNOT_DEACTIVATE_SELF")
        void mapsCannotDeactivateSelf() {
            given(adminUserService.deactivate(ADMIN_ID, ADMIN_ID))
                    .willThrow(new UserException(UserErrorCode.CANNOT_DEACTIVATE_SELF));

            assertErrorCode(asAdmin(mvc.post().uri(BASE_PATH + "/{userId}/deactivate", ADMIN_ID)).exchange(),
                    HttpStatus.CONFLICT, "CANNOT_DEACTIVATE_SELF");
        }

        @Test
        @DisplayName("활성화 결과 상태를 돌려준다")
        void activates() {
            given(adminUserService.activate(USER_ID)).willReturn(new UserStatusResponse(USER_ID, UserStatus.PENDING));

            MvcTestResult result = asAdmin(mvc.post().uri(BASE_PATH + "/{userId}/activate", USER_ID)).exchange();

            assertThat(result).hasStatusOk();
            assertThat(result).bodyJson().extractingPath("$.data.status").isEqualTo("PENDING");
        }

        @Test
        @DisplayName("비밀번호 초기화는 토큰 sub를 요청자 ID로 넘기고 임시 비밀번호를 돌려준다")
        void resetsPassword() {
            given(adminUserService.resetPassword(USER_ID, ADMIN_ID))
                    .willReturn(new ResetPasswordResponse(USER_ID, UserStatus.PENDING, "Nw4kP9sT2bVe"));

            MvcTestResult result = asAdmin(mvc.post().uri(BASE_PATH + "/{userId}/reset-password", USER_ID)).exchange();

            assertThat(result).hasStatusOk();
            assertThat(result).bodyJson().extractingPath("$.data.temporaryPassword").isEqualTo("Nw4kP9sT2bVe");
        }
    }
}
