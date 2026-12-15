package com.preber.erpuser.user.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

import com.preber.erpcommon.web.exception.CommonErrorCode;
import com.preber.erpcommon.web.exception.CommonException;
import com.preber.erpcommon.web.request.SortSpec;
import com.preber.erpcommon.web.response.PageResponse;
import com.preber.erpuser.auth.domain.UserCredential;
import com.preber.erpuser.auth.domain.repository.RefreshTokenRepository;
import com.preber.erpuser.auth.domain.repository.UserCredentialRepository;
import com.preber.erpuser.auth.infra.password.TemporaryPasswordGenerator;
import com.preber.erpuser.user.api.dto.request.CreateUserRequest;
import com.preber.erpuser.user.api.dto.request.UpdateUserRequest;
import com.preber.erpuser.user.api.dto.request.UserSearchRequest;
import com.preber.erpuser.user.api.dto.response.CreateUserResponse;
import com.preber.erpuser.user.api.dto.response.LoginHistoryResponse;
import com.preber.erpuser.user.api.dto.response.ResetPasswordResponse;
import com.preber.erpuser.user.api.dto.response.UserDetailResponse;
import com.preber.erpuser.user.api.dto.response.UserStatusResponse;
import com.preber.erpuser.user.api.dto.response.UserSummaryResponse;
import com.preber.erpuser.user.domain.LoginHistory;
import com.preber.erpuser.user.domain.Role;
import com.preber.erpuser.user.domain.TenancyType;
import com.preber.erpuser.user.domain.User;
import com.preber.erpuser.user.domain.UserStatus;
import com.preber.erpuser.user.domain.repository.LoginHistoryRepository;
import com.preber.erpuser.user.domain.repository.UserRepository;
import com.preber.erpuser.user.domain.repository.UserSearchCondition;
import com.preber.erpuser.user.domain.repository.UserSortField;
import com.preber.erpuser.user.exception.UserErrorCode;
import com.preber.erpuser.user.exception.UserException;
import com.preber.erpuser.user.infra.warehouse.BranchWarehouseVerifier;
import com.preber.erpuser.user.infra.warehouse.InventoryWarehouse;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AdminUserServiceTest {

    private static final Long ADMIN_ID = 1L;
    private static final Long NEW_USER_ID = 13L;
    private static final Long WAREHOUSE_ID = 102L;
    private static final String TEMPORARY_PASSWORD = "Xa7k2Pq9Lm3T";
    private static final Instant NOW = Instant.parse("2026-12-15T01:00:00Z");

    // 실제 BCrypt를 쓰되 테스트 속도를 위해 강도 4 사용(운영은 10)
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    @Mock
    private UserRepository userRepository;
    @Mock
    private UserCredentialRepository userCredentialRepository;
    @Mock
    private LoginHistoryRepository loginHistoryRepository;
    @Mock
    private RefreshTokenRepository refreshTokenRepository;
    @Mock
    private BranchWarehouseVerifier branchWarehouseVerifier;
    @Mock
    private TemporaryPasswordGenerator temporaryPasswordGenerator;

    private AdminUserService adminUserService;

    @BeforeEach
    void setUp() {
        adminUserService = new AdminUserService(userRepository, userCredentialRepository, loginHistoryRepository,
                refreshTokenRepository, branchWarehouseVerifier, temporaryPasswordGenerator, passwordEncoder, clock);
    }

    private static User savedUser(Long id, String employeeNumber) {
        User user = User.builder()
                .employeeNumber(employeeNumber)
                .name("김본사")
                .role(Role.HQ_STAFF)
                .warehouseName("본사")
                .build();
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    private static User savedUser(Long id, Role role, Long warehouseId, String warehouseName) {
        User user = User.builder()
                .employeeNumber("E" + id)
                .name("이직원")
                .position("사원")
                .role(role)
                .warehouseId(warehouseId)
                .warehouseName(warehouseName)
                .build();
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    private static UserException assertUserException(Throwable thrown, UserErrorCode errorCode) {
        assertThat(thrown).isInstanceOf(UserException.class);
        UserException exception = (UserException) thrown;
        assertThat(exception.getErrorCode()).isEqualTo(errorCode);
        return exception;
    }

    @Nested
    @DisplayName("US-04 사용자 등록")
    class Create {

        // 저장 시 DB가 ID를 채우는 것처럼 흉내낸다.
        private void givenSaveSucceeds() {
            given(userRepository.saveAndFlush(any(User.class))).willAnswer(invocation -> {
                User user = invocation.getArgument(0);
                ReflectionTestUtils.setField(user, "id", NEW_USER_ID);
                return user;
            });
            given(temporaryPasswordGenerator.generate()).willReturn(TEMPORARY_PASSWORD);
        }

        @Test
        @DisplayName("본사 역할은 Inventory를 부르지 않고 소속 '본사', PENDING으로 등록하고 임시 비밀번호를 돌려준다")
        void createsHqUser() {
            givenSaveSucceeds();
            CreateUserRequest request = new CreateUserRequest("HQ002", "김본사", Role.HQ_MANAGER, null, "과장");

            CreateUserResponse response = adminUserService.create(request, ADMIN_ID);

            assertThat(response.id()).isEqualTo(NEW_USER_ID);
            assertThat(response.employeeNumber()).isEqualTo("HQ002");
            assertThat(response.role()).isEqualTo(Role.HQ_MANAGER);
            assertThat(response.tenancyType()).isEqualTo(TenancyType.HQ);
            assertThat(response.warehouseId()).isNull();
            assertThat(response.warehouseName()).isEqualTo("본사");
            assertThat(response.status()).isEqualTo(UserStatus.PENDING);
            assertThat(response.temporaryPassword()).isEqualTo(TEMPORARY_PASSWORD);
            then(branchWarehouseVerifier).shouldHaveNoInteractions();

            ArgumentCaptor<User> savedUser = ArgumentCaptor.forClass(User.class);
            then(userRepository).should().saveAndFlush(savedUser.capture());
            assertThat(savedUser.getValue().getCreatedByUserId()).isEqualTo(ADMIN_ID);
        }

        @Test
        @DisplayName("지점 역할은 Inventory에서 확인한 창고명을 소속명으로 저장한다")
        void createsBranchUserWithWarehouseName() {
            givenSaveSucceeds();
            given(branchWarehouseVerifier.verify(WAREHOUSE_ID))
                    .willReturn(new InventoryWarehouse(WAREHOUSE_ID, "강남 지점", "BRANCH", true));
            CreateUserRequest request = new CreateUserRequest("BR002", "박지점", Role.BRANCH_STAFF, WAREHOUSE_ID, null);

            CreateUserResponse response = adminUserService.create(request, ADMIN_ID);

            assertThat(response.tenancyType()).isEqualTo(TenancyType.BRANCH);
            assertThat(response.warehouseId()).isEqualTo(WAREHOUSE_ID);
            assertThat(response.warehouseName()).isEqualTo("강남 지점");
        }

        @Test
        @DisplayName("자격 증명에는 임시 비밀번호의 BCrypt 해시만 저장하고, 변경 필요 상태로 둔다")
        void savesOnlyHashedTemporaryPassword() {
            givenSaveSucceeds();
            CreateUserRequest request = new CreateUserRequest("HQ002", "김본사", Role.HQ_STAFF, null, null);

            adminUserService.create(request, ADMIN_ID);

            ArgumentCaptor<UserCredential> credential = ArgumentCaptor.forClass(UserCredential.class);
            then(userCredentialRepository).should().save(credential.capture());
            assertThat(credential.getValue().getUserId()).isEqualTo(NEW_USER_ID);
            assertThat(credential.getValue().getPasswordHash()).isNotEqualTo(TEMPORARY_PASSWORD);
            assertThat(passwordEncoder.matches(TEMPORARY_PASSWORD, credential.getValue().getPasswordHash())).isTrue();
            assertThat(credential.getValue().isPasswordChangeRequired()).isTrue();
        }

        @Test
        @DisplayName("사번이 이미 있으면 Inventory를 부르지 않고 DUPLICATE_EMPLOYEE_NUMBER")
        void rejectsDuplicateEmployeeNumber() {
            given(userRepository.existsByEmployeeNumber("BR002")).willReturn(true);
            CreateUserRequest request = new CreateUserRequest("BR002", "박지점", Role.BRANCH_STAFF, WAREHOUSE_ID, null);

            Throwable thrown = catchThrowable(() -> adminUserService.create(request, ADMIN_ID));

            assertUserException(thrown, UserErrorCode.DUPLICATE_EMPLOYEE_NUMBER);
            then(branchWarehouseVerifier).shouldHaveNoInteractions();
            then(userRepository).should(never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("중복 확인 뒤 같은 사번이 먼저 저장돼 유니크 제약에 걸려도 DUPLICATE_EMPLOYEE_NUMBER")
        void rejectsDuplicateOnUniqueConstraint() {
            given(userRepository.saveAndFlush(any(User.class)))
                    .willThrow(new DataIntegrityViolationException("UK_USERS_EMPLOYEE_NUMBER"));
            CreateUserRequest request = new CreateUserRequest("HQ002", "김본사", Role.HQ_STAFF, null, null);

            Throwable thrown = catchThrowable(() -> adminUserService.create(request, ADMIN_ID));

            assertUserException(thrown, UserErrorCode.DUPLICATE_EMPLOYEE_NUMBER);
            then(userCredentialRepository).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("본사 역할에 warehouseId가 있으면 Inventory를 부르지 않고 ROLE_TENANCY_MISMATCH")
        void rejectsHqRoleWithWarehouse() {
            CreateUserRequest request = new CreateUserRequest("HQ002", "김본사", Role.HQ_STAFF, WAREHOUSE_ID, null);

            Throwable thrown = catchThrowable(() -> adminUserService.create(request, ADMIN_ID));

            assertUserException(thrown, UserErrorCode.ROLE_TENANCY_MISMATCH);
            then(branchWarehouseVerifier).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("지점 역할에 warehouseId가 없으면 ROLE_TENANCY_MISMATCH")
        void rejectsBranchRoleWithoutWarehouse() {
            CreateUserRequest request = new CreateUserRequest("BR002", "박지점", Role.BRANCH_MANAGER, null, null);

            Throwable thrown = catchThrowable(() -> adminUserService.create(request, ADMIN_ID));

            assertUserException(thrown, UserErrorCode.ROLE_TENANCY_MISMATCH);
            then(branchWarehouseVerifier).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("창고 확인에 실패하면(INVALID_TENANCY 등) 사용자를 저장하지 않는다")
        void doesNotSaveWhenWarehouseInvalid() {
            given(branchWarehouseVerifier.verify(WAREHOUSE_ID))
                    .willThrow(new UserException(UserErrorCode.INVALID_TENANCY));
            CreateUserRequest request = new CreateUserRequest("BR002", "박지점", Role.BRANCH_STAFF, WAREHOUSE_ID, null);

            Throwable thrown = catchThrowable(() -> adminUserService.create(request, ADMIN_ID));

            assertUserException(thrown, UserErrorCode.INVALID_TENANCY);
            then(userRepository).should(never()).saveAndFlush(any());
            then(userCredentialRepository).shouldHaveNoInteractions();
        }
    }

    @Nested
    @DisplayName("US-03 사용자 목록")
    class Search {

        private static UserSearchRequest request(String sort, Integer page, Integer size) {
            return new UserSearchRequest("BR", Role.BRANCH_STAFF, TenancyType.BRANCH, WAREHOUSE_ID,
                    UserStatus.ACTIVE, page, size, sort);
        }

        @SuppressWarnings("unchecked")
        private ArgumentCaptor<SortSpec<UserSortField>> sortCaptor() {
            return ArgumentCaptor.forClass(SortSpec.class);
        }

        @Test
        @DisplayName("검색 조건과 페이지를 넘기고, 결과를 PageResponse로 감싼다")
        void searchesWithConditionAndPage() {
            User found = savedUser(12L, "BR001");
            given(userRepository.search(any(), any(), any()))
                    .willAnswer(invocation -> new PageImpl<>(List.of(found), invocation.getArgument(2, Pageable.class), 11));

            PageResponse<UserSummaryResponse> response = adminUserService.search(request("name,asc", 1, 10));

            ArgumentCaptor<UserSearchCondition> condition = ArgumentCaptor.forClass(UserSearchCondition.class);
            ArgumentCaptor<SortSpec<UserSortField>> sort = sortCaptor();
            ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
            then(userRepository).should().search(condition.capture(), sort.capture(), pageable.capture());
            assertThat(condition.getValue()).isEqualTo(new UserSearchCondition(
                    "BR", Role.BRANCH_STAFF, TenancyType.BRANCH, WAREHOUSE_ID, UserStatus.ACTIVE));
            assertThat(sort.getValue()).isEqualTo(new SortSpec<>(UserSortField.NAME, Sort.Direction.ASC));
            assertThat(pageable.getValue()).isEqualTo(PageRequest.of(1, 10));

            assertThat(response.getContent()).extracting(UserSummaryResponse::employeeNumber).containsExactly("BR001");
            assertThat(response.getTotalElements()).isEqualTo(11);
            assertThat(response.isHasNext()).isFalse();
        }

        @Test
        @DisplayName("sort, page, size를 생략하면 최근 등록 순, 0페이지, 10건")
        void appliesDefaults() {
            given(userRepository.search(any(), any(), any())).willReturn(new PageImpl<>(List.of()));

            adminUserService.search(request(null, null, null));

            ArgumentCaptor<SortSpec<UserSortField>> sort = sortCaptor();
            ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
            then(userRepository).should().search(any(), sort.capture(), pageable.capture());
            assertThat(sort.getValue()).isEqualTo(new SortSpec<>(UserSortField.CREATED_AT, Sort.Direction.DESC));
            assertThat(pageable.getValue()).isEqualTo(PageRequest.of(0, 10));
        }

        @Test
        @DisplayName("허용하지 않는 정렬 필드면 조회하지 않고 SORT_NOT_ALLOWED")
        void rejectsUnknownSortField() {
            Throwable thrown = catchThrowable(() -> adminUserService.search(request("status,asc", null, null)));

            assertThat(thrown).isInstanceOfSatisfying(CommonException.class,
                    exception -> assertThat(exception.getErrorCode()).isEqualTo(CommonErrorCode.SORT_NOT_ALLOWED));
            then(userRepository).shouldHaveNoInteractions();
        }
    }

    @Nested
    @DisplayName("US-05 사용자 상세")
    class GetUser {

        @Test
        @DisplayName("사용자 정보와 자격 증명의 비밀번호 변경 시각을 함께 돌려준다")
        void returnsDetailWithPasswordChangedAt() {
            Instant changedAt = Instant.parse("2026-12-01T00:05:00Z");
            UserCredential credential = UserCredential.builder().userId(12L).passwordHash("hash").build();
            credential.changePassword("new-hash", changedAt);
            given(userRepository.findById(12L)).willReturn(Optional.of(savedUser(12L, "HQ001")));
            given(userCredentialRepository.findById(12L)).willReturn(Optional.of(credential));

            UserDetailResponse response = adminUserService.getUser(12L);

            assertThat(response.id()).isEqualTo(12L);
            assertThat(response.employeeNumber()).isEqualTo("HQ001");
            assertThat(response.passwordChangedAt()).isEqualTo(changedAt);
        }

        @Test
        @DisplayName("비밀번호를 바꾼 적이 없으면 passwordChangedAt은 null")
        void returnsNullPasswordChangedAtWhenNeverChanged() {
            given(userRepository.findById(12L)).willReturn(Optional.of(savedUser(12L, "HQ001")));
            given(userCredentialRepository.findById(12L)).willReturn(Optional.of(
                    UserCredential.builder().userId(12L).passwordHash("hash").build()));

            assertThat(adminUserService.getUser(12L).passwordChangedAt()).isNull();
        }

        @Test
        @DisplayName("사용자가 없으면 USER_NOT_FOUND")
        void rejectsUnknownUser() {
            given(userRepository.findById(99L)).willReturn(Optional.empty());

            assertUserException(catchThrowable(() -> adminUserService.getUser(99L)), UserErrorCode.USER_NOT_FOUND);
        }
    }

    @Nested
    @DisplayName("US-06 사용자 로그인 기록")
    class GetLoginHistories {

        private final LoginHistory history = LoginHistory.builder()
                .userId(12L)
                .loggedInAt(Instant.parse("2026-12-09T23:55:00Z"))
                .ipAddress("203.0.113.10")
                .userAgent("Mozilla/5.0")
                .build();

        @Test
        @DisplayName("요청한 개수만큼 최신순 기록을 돌려준다")
        void returnsLatestHistories() {
            given(userRepository.existsById(12L)).willReturn(true);
            given(loginHistoryRepository.findByUserIdOrderByLoggedInAtDescIdDesc(12L, Limit.of(20)))
                    .willReturn(List.of(history));

            List<LoginHistoryResponse> response = adminUserService.getLoginHistories(12L, 20);

            assertThat(response).containsExactly(new LoginHistoryResponse(
                    Instant.parse("2026-12-09T23:55:00Z"), "203.0.113.10", "Mozilla/5.0"));
        }

        @Test
        @DisplayName("size를 생략하면 5건")
        void defaultsToFive() {
            given(userRepository.existsById(12L)).willReturn(true);
            given(loginHistoryRepository.findByUserIdOrderByLoggedInAtDescIdDesc(12L, Limit.of(5)))
                    .willReturn(List.of());

            assertThat(adminUserService.getLoginHistories(12L, null)).isEmpty();
        }

        @Test
        @DisplayName("사용자가 없으면 기록을 조회하지 않고 USER_NOT_FOUND")
        void rejectsUnknownUser() {
            given(userRepository.existsById(99L)).willReturn(false);

            assertUserException(catchThrowable(() -> adminUserService.getLoginHistories(99L, null)),
                    UserErrorCode.USER_NOT_FOUND);
            then(loginHistoryRepository).shouldHaveNoInteractions();
        }
    }

    @Nested
    @DisplayName("US-07 사용자 수정")
    class Update {

        private static final Long USER_ID = 31L;
        private static final Long OTHER_WAREHOUSE_ID = 103L;

        private User givenUser(Role role, Long warehouseId, String warehouseName) {
            User user = savedUser(USER_ID, role, warehouseId, warehouseName);
            given(userRepository.findById(USER_ID)).willReturn(Optional.of(user));
            return user;
        }

        private void givenWarehouse(Long warehouseId, String name) {
            given(branchWarehouseVerifier.verify(warehouseId))
                    .willReturn(new InventoryWarehouse(warehouseId, name, "BRANCH", true));
        }

        private UserDetailResponse update(UpdateUserRequest request) {
            return adminUserService.update(USER_ID, request);
        }

        @Test
        @DisplayName("빈 요청이면 아무것도 바꾸지 않고 Inventory도 부르지 않는다")
        void keepsEverythingOnEmptyRequest() {
            givenUser(Role.BRANCH_STAFF, WAREHOUSE_ID, "강남 지점");

            UserDetailResponse response = update(new UpdateUserRequest(null, null, null, null));

            assertThat(response.name()).isEqualTo("이직원");
            assertThat(response.position()).isEqualTo("사원");
            assertThat(response.role()).isEqualTo(Role.BRANCH_STAFF);
            assertThat(response.warehouseId()).isEqualTo(WAREHOUSE_ID);
            assertThat(response.warehouseName()).isEqualTo("강남 지점");
            then(branchWarehouseVerifier).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("이름과 직책만 바꾸고, 빈 직책은 지운다")
        void changesNameAndClearsPosition() {
            givenUser(Role.HQ_STAFF, null, "본사");

            UserDetailResponse response = update(new UpdateUserRequest("김수정", null, null, ""));

            assertThat(response.name()).isEqualTo("김수정");
            assertThat(response.position()).isNull();
            assertThat(response.role()).isEqualTo(Role.HQ_STAFF);
        }

        @Test
        @DisplayName("지점 역할끼리 바꾸면서 창고를 생략하면 소속 지점과 창고명을 유지하고 Inventory를 부르지 않는다")
        void keepsBranchWhenRoleChangesWithinBranch() {
            givenUser(Role.BRANCH_STAFF, WAREHOUSE_ID, "강남 지점");

            UserDetailResponse response = update(new UpdateUserRequest(null, Role.BRANCH_MANAGER, null, "과장"));

            assertThat(response.role()).isEqualTo(Role.BRANCH_MANAGER);
            assertThat(response.warehouseId()).isEqualTo(WAREHOUSE_ID);
            assertThat(response.warehouseName()).isEqualTo("강남 지점");
            assertThat(response.position()).isEqualTo("과장");
            then(branchWarehouseVerifier).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("소속 지점을 바꾸면 Inventory에서 확인한 창고명으로 다시 스냅샷한다")
        void verifiesNewBranch() {
            givenUser(Role.BRANCH_STAFF, WAREHOUSE_ID, "강남 지점");
            givenWarehouse(OTHER_WAREHOUSE_ID, "잠실 지점");

            UserDetailResponse response = update(new UpdateUserRequest(null, null, OTHER_WAREHOUSE_ID, null));

            assertThat(response.warehouseId()).isEqualTo(OTHER_WAREHOUSE_ID);
            assertThat(response.warehouseName()).isEqualTo("잠실 지점");
        }

        @Test
        @DisplayName("본사 역할에서 지점 역할로 바꾸면 창고를 확인하고 소속 유형도 지점이 된다")
        void changesHqToBranch() {
            givenUser(Role.HQ_STAFF, null, "본사");
            givenWarehouse(WAREHOUSE_ID, "강남 지점");

            UserDetailResponse response = update(new UpdateUserRequest(null, Role.BRANCH_MANAGER, WAREHOUSE_ID, null));

            assertThat(response.tenancyType()).isEqualTo(TenancyType.BRANCH);
            assertThat(response.warehouseId()).isEqualTo(WAREHOUSE_ID);
            assertThat(response.warehouseName()).isEqualTo("강남 지점");
        }

        @Test
        @DisplayName("지점 역할에서 본사 역할로 바꾸면 창고 없이 소속 '본사'가 된다")
        void changesBranchToHq() {
            givenUser(Role.BRANCH_MANAGER, WAREHOUSE_ID, "강남 지점");

            UserDetailResponse response = update(new UpdateUserRequest(null, Role.HQ_MANAGER, null, null));

            assertThat(response.tenancyType()).isEqualTo(TenancyType.HQ);
            assertThat(response.warehouseId()).isNull();
            assertThat(response.warehouseName()).isEqualTo("본사");
            then(branchWarehouseVerifier).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("본사 역할에서 지점 역할로 바꾸면서 창고를 생략하면 ROLE_TENANCY_MISMATCH")
        void rejectsHqToBranchWithoutWarehouse() {
            User user = givenUser(Role.HQ_STAFF, null, "본사");

            Throwable thrown = catchThrowable(() -> update(new UpdateUserRequest(null, Role.BRANCH_STAFF, null, null)));

            assertUserException(thrown, UserErrorCode.ROLE_TENANCY_MISMATCH);
            assertThat(user.getRole()).isEqualTo(Role.HQ_STAFF);
            then(branchWarehouseVerifier).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("본사 역할에 창고를 보내면 Inventory를 부르지 않고 ROLE_TENANCY_MISMATCH")
        void rejectsHqRoleWithWarehouse() {
            givenUser(Role.BRANCH_STAFF, WAREHOUSE_ID, "강남 지점");

            Throwable thrown = catchThrowable(() -> update(new UpdateUserRequest(null, Role.HQ_STAFF, WAREHOUSE_ID, null)));

            assertUserException(thrown, UserErrorCode.ROLE_TENANCY_MISMATCH);
            then(branchWarehouseVerifier).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("새 창고 확인에 실패하면 아무것도 바꾸지 않는다")
        void keepsUserWhenWarehouseInvalid() {
            User user = givenUser(Role.BRANCH_STAFF, WAREHOUSE_ID, "강남 지점");
            given(branchWarehouseVerifier.verify(OTHER_WAREHOUSE_ID))
                    .willThrow(new UserException(UserErrorCode.INVALID_TENANCY));

            Throwable thrown = catchThrowable(() -> update(new UpdateUserRequest("김수정", null, OTHER_WAREHOUSE_ID, null)));

            assertUserException(thrown, UserErrorCode.INVALID_TENANCY);
            assertThat(user.getWarehouseId()).isEqualTo(WAREHOUSE_ID);
            assertThat(user.getName()).isEqualTo("이직원");
        }

        @Test
        @DisplayName("사용자가 없으면 USER_NOT_FOUND")
        void rejectsUnknownUser() {
            given(userRepository.findById(USER_ID)).willReturn(Optional.empty());

            assertUserException(catchThrowable(() -> update(new UpdateUserRequest("김수정", null, null, null))),
                    UserErrorCode.USER_NOT_FOUND);
        }

        @Nested
        @DisplayName("마지막 활성 ADMIN 보호")
        class LastAdmin {

            @Test
            @DisplayName("마지막 활성 ADMIN을 다른 역할로 바꾸면 LAST_ADMIN이고 역할을 유지한다")
            void rejectsDemotingLastAdmin() {
                User admin = givenUser(Role.ADMIN, null, "본사");
                given(userRepository.countByRoleAndStatusNot(Role.ADMIN, UserStatus.INACTIVE)).willReturn(1L);

                Throwable thrown = catchThrowable(() -> update(new UpdateUserRequest(null, Role.HQ_MANAGER, null, null)));

                assertUserException(thrown, UserErrorCode.LAST_ADMIN);
                assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
            }

            @Test
            @DisplayName("다른 활성 ADMIN이 있으면 역할을 바꿀 수 있다")
            void allowsDemotingWhenAnotherAdminExists() {
                givenUser(Role.ADMIN, null, "본사");
                given(userRepository.countByRoleAndStatusNot(Role.ADMIN, UserStatus.INACTIVE)).willReturn(2L);

                assertThat(update(new UpdateUserRequest(null, Role.HQ_MANAGER, null, null)).role())
                        .isEqualTo(Role.HQ_MANAGER);
            }

            @Test
            @DisplayName("비활성 ADMIN은 활성 ADMIN 수에 들지 않으므로 세지 않고 바꿀 수 있다")
            void allowsDemotingInactiveAdmin() {
                User admin = givenUser(Role.ADMIN, null, "본사");
                admin.deactivate();

                assertThat(update(new UpdateUserRequest(null, Role.HQ_STAFF, null, null)).role())
                        .isEqualTo(Role.HQ_STAFF);
                then(userRepository).should(never()).countByRoleAndStatusNot(any(), any());
            }

            @Test
            @DisplayName("ADMIN 역할을 유지하는 수정은 세지 않는다")
            void doesNotCountWhenStillAdmin() {
                givenUser(Role.ADMIN, null, "본사");

                update(new UpdateUserRequest("관리자2", Role.ADMIN, null, null));

                then(userRepository).should(never()).countByRoleAndStatusNot(any(), any());
            }
        }
    }

    @Nested
    @DisplayName("US-08 사용자 비활성화")
    class Deactivate {

        private static final Long USER_ID = 31L;

        private User givenUser(Role role) {
            User user = savedUser(USER_ID, role, null, "본사");
            given(userRepository.findById(USER_ID)).willReturn(Optional.of(user));
            return user;
        }

        @Test
        @DisplayName("INACTIVE로 바꾸고 대상자의 Refresh Token을 모두 폐기한다")
        void deactivatesAndRevokesTokens() {
            givenUser(Role.HQ_STAFF);

            UserStatusResponse response = adminUserService.deactivate(USER_ID, ADMIN_ID);

            assertThat(response).isEqualTo(new UserStatusResponse(USER_ID, UserStatus.INACTIVE));
            then(refreshTokenRepository).should().revokeAllByUserId(USER_ID, NOW);
        }

        @Test
        @DisplayName("자기 자신이면 조회하지 않고 CANNOT_DEACTIVATE_SELF")
        void rejectsSelf() {
            Throwable thrown = catchThrowable(() -> adminUserService.deactivate(ADMIN_ID, ADMIN_ID));

            assertUserException(thrown, UserErrorCode.CANNOT_DEACTIVATE_SELF);
            then(userRepository).shouldHaveNoInteractions();
            then(refreshTokenRepository).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("이미 INACTIVE면 INVALID_STATUS이고 토큰을 건드리지 않는다")
        void rejectsInactiveUser() {
            givenUser(Role.HQ_STAFF).deactivate();

            Throwable thrown = catchThrowable(() -> adminUserService.deactivate(USER_ID, ADMIN_ID));

            assertUserException(thrown, UserErrorCode.INVALID_STATUS);
            then(refreshTokenRepository).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("마지막 활성 ADMIN이면 LAST_ADMIN이고 상태를 유지한다")
        void rejectsLastAdmin() {
            User admin = givenUser(Role.ADMIN);
            given(userRepository.countByRoleAndStatusNot(Role.ADMIN, UserStatus.INACTIVE)).willReturn(1L);

            Throwable thrown = catchThrowable(() -> adminUserService.deactivate(USER_ID, ADMIN_ID));

            assertUserException(thrown, UserErrorCode.LAST_ADMIN);
            assertThat(admin.getStatus()).isEqualTo(UserStatus.PENDING);
            then(refreshTokenRepository).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("다른 활성 ADMIN이 있으면 ADMIN도 비활성화할 수 있다")
        void deactivatesAdminWhenAnotherExists() {
            givenUser(Role.ADMIN);
            given(userRepository.countByRoleAndStatusNot(Role.ADMIN, UserStatus.INACTIVE)).willReturn(2L);

            assertThat(adminUserService.deactivate(USER_ID, ADMIN_ID).status()).isEqualTo(UserStatus.INACTIVE);
        }

        @Test
        @DisplayName("사용자가 없으면 USER_NOT_FOUND")
        void rejectsUnknownUser() {
            given(userRepository.findById(USER_ID)).willReturn(Optional.empty());

            assertUserException(catchThrowable(() -> adminUserService.deactivate(USER_ID, ADMIN_ID)),
                    UserErrorCode.USER_NOT_FOUND);
        }
    }

    @Nested
    @DisplayName("US-09 사용자 활성화")
    class Activate {

        private static final Long USER_ID = 31L;

        private User givenInactiveUser(boolean passwordChangeRequired) {
            User user = savedUser(USER_ID, Role.HQ_STAFF, null, "본사");
            user.deactivate();
            given(userRepository.findById(USER_ID)).willReturn(Optional.of(user));
            UserCredential credential = UserCredential.builder().userId(USER_ID).passwordHash("hash").build();
            if (!passwordChangeRequired) {
                credential.changePassword("new-hash", NOW);
            }
            given(userCredentialRepository.findById(USER_ID)).willReturn(Optional.of(credential));
            return user;
        }

        @Test
        @DisplayName("비밀번호를 바꾼 계정은 ACTIVE로 돌아간다")
        void activatesToActive() {
            givenInactiveUser(false);

            assertThat(adminUserService.activate(USER_ID)).isEqualTo(new UserStatusResponse(USER_ID, UserStatus.ACTIVE));
        }

        @Test
        @DisplayName("비밀번호 변경이 필요한 계정은 PENDING으로 돌아간다")
        void activatesToPending() {
            givenInactiveUser(true);

            assertThat(adminUserService.activate(USER_ID).status()).isEqualTo(UserStatus.PENDING);
        }

        @Test
        @DisplayName("INACTIVE가 아니면 INVALID_STATUS")
        void rejectsNotInactiveUser() {
            given(userRepository.findById(USER_ID)).willReturn(Optional.of(savedUser(USER_ID, Role.HQ_STAFF, null, "본사")));
            given(userCredentialRepository.findById(USER_ID)).willReturn(Optional.of(
                    UserCredential.builder().userId(USER_ID).passwordHash("hash").build()));

            assertUserException(catchThrowable(() -> adminUserService.activate(USER_ID)), UserErrorCode.INVALID_STATUS);
        }

        @Test
        @DisplayName("사용자가 없으면 USER_NOT_FOUND")
        void rejectsUnknownUser() {
            given(userRepository.findById(USER_ID)).willReturn(Optional.empty());

            assertUserException(catchThrowable(() -> adminUserService.activate(USER_ID)), UserErrorCode.USER_NOT_FOUND);
        }
    }

    @Nested
    @DisplayName("US-10 비밀번호 초기화")
    class ResetPassword {

        private static final Long USER_ID = 31L;

        private UserCredential givenUserWithCredential(User user) {
            given(userRepository.findById(USER_ID)).willReturn(Optional.of(user));
            UserCredential credential = UserCredential.builder().userId(USER_ID).passwordHash("old-hash").build();
            credential.changePassword("changed-hash", NOW.minusSeconds(3600));
            given(userCredentialRepository.findById(USER_ID)).willReturn(Optional.of(credential));
            return credential;
        }

        private User activeUser() {
            User user = savedUser(USER_ID, Role.HQ_STAFF, null, "본사");
            user.activate();
            return user;
        }

        @Test
        @DisplayName("ACTIVE 계정은 PENDING이 되고, 임시 비밀번호의 해시를 저장하고 변경 필요로 둔다")
        void resetsActiveUser() {
            given(temporaryPasswordGenerator.generate()).willReturn(TEMPORARY_PASSWORD);
            UserCredential credential = givenUserWithCredential(activeUser());

            ResetPasswordResponse response = adminUserService.resetPassword(USER_ID, ADMIN_ID);

            assertThat(response).isEqualTo(new ResetPasswordResponse(USER_ID, UserStatus.PENDING, TEMPORARY_PASSWORD));
            assertThat(passwordEncoder.matches(TEMPORARY_PASSWORD, credential.getPasswordHash())).isTrue();
            assertThat(credential.isPasswordChangeRequired()).isTrue();
            then(refreshTokenRepository).should().revokeAllByUserId(USER_ID, NOW);
        }

        @Test
        @DisplayName("INACTIVE 계정은 상태를 유지하고, 활성화하면 PENDING으로 돌아간다")
        void keepsInactiveUser() {
            given(temporaryPasswordGenerator.generate()).willReturn(TEMPORARY_PASSWORD);
            User user = activeUser();
            user.deactivate();
            givenUserWithCredential(user);

            ResetPasswordResponse response = adminUserService.resetPassword(USER_ID, ADMIN_ID);

            assertThat(response.status()).isEqualTo(UserStatus.INACTIVE);
            assertThat(adminUserService.activate(USER_ID).status()).isEqualTo(UserStatus.PENDING);
        }

        @Test
        @DisplayName("자기 자신이면 조회하지 않고 CANNOT_RESET_SELF")
        void rejectsSelf() {
            Throwable thrown = catchThrowable(() -> adminUserService.resetPassword(ADMIN_ID, ADMIN_ID));

            assertUserException(thrown, UserErrorCode.CANNOT_RESET_SELF);
            then(userRepository).shouldHaveNoInteractions();
            then(temporaryPasswordGenerator).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("사용자가 없으면 USER_NOT_FOUND")
        void rejectsUnknownUser() {
            given(userRepository.findById(USER_ID)).willReturn(Optional.empty());

            assertUserException(catchThrowable(() -> adminUserService.resetPassword(USER_ID, ADMIN_ID)),
                    UserErrorCode.USER_NOT_FOUND);
            then(refreshTokenRepository).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("응답 toString에는 임시 비밀번호를 남기지 않는다")
        void masksTemporaryPasswordInToString() {
            ResetPasswordResponse response = new ResetPasswordResponse(USER_ID, UserStatus.PENDING, TEMPORARY_PASSWORD);

            assertThat(response.toString()).doesNotContain(TEMPORARY_PASSWORD).contains("temporaryPassword=****");
        }
    }
}
