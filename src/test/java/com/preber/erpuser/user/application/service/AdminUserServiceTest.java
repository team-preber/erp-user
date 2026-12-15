package com.preber.erpuser.user.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

import com.preber.erpuser.auth.domain.UserCredential;
import com.preber.erpuser.auth.domain.repository.UserCredentialRepository;
import com.preber.erpuser.auth.infra.password.TemporaryPasswordGenerator;
import com.preber.erpuser.user.api.dto.request.CreateUserRequest;
import com.preber.erpuser.user.api.dto.response.CreateUserResponse;
import com.preber.erpuser.user.domain.Role;
import com.preber.erpuser.user.domain.TenancyType;
import com.preber.erpuser.user.domain.User;
import com.preber.erpuser.user.domain.UserStatus;
import com.preber.erpuser.user.domain.repository.UserRepository;
import com.preber.erpuser.user.exception.UserErrorCode;
import com.preber.erpuser.user.exception.UserException;
import com.preber.erpuser.user.infra.warehouse.BranchWarehouseVerifier;
import com.preber.erpuser.user.infra.warehouse.InventoryWarehouse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AdminUserServiceTest {

    private static final Long ADMIN_ID = 1L;
    private static final Long NEW_USER_ID = 13L;
    private static final Long WAREHOUSE_ID = 102L;
    private static final String TEMPORARY_PASSWORD = "Xa7k2Pq9Lm3T";

    // 실제 BCrypt를 쓰되 테스트 속도를 위해 강도 4 사용(운영은 10)
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);

    @Mock
    private UserRepository userRepository;
    @Mock
    private UserCredentialRepository userCredentialRepository;
    @Mock
    private BranchWarehouseVerifier branchWarehouseVerifier;
    @Mock
    private TemporaryPasswordGenerator temporaryPasswordGenerator;

    private AdminUserService adminUserService;

    @BeforeEach
    void setUp() {
        adminUserService = new AdminUserService(userRepository, userCredentialRepository,
                branchWarehouseVerifier, temporaryPasswordGenerator, passwordEncoder);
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
}
