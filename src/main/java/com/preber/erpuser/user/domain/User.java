package com.preber.erpuser.user.domain;

import com.preber.erpuser.global.entity.BaseTimeEntity;
import com.preber.erpuser.user.exception.UserErrorCode;
import com.preber.erpuser.user.exception.UserException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 사용자 계정 엔티티
 * 상태 전이 규칙은 UserStatus가 가짐
 * 빈 값, 길이, 공백 정리 같은 입력 검증은 요청 DTO가 맡고, 엔티티는 업무 규칙만 검증
 */
@Getter
@Entity
@Table(
        name = "users",
        uniqueConstraints = @UniqueConstraint(name = "UK_USERS_EMPLOYEE_NUMBER", columnNames = "employee_number")
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User extends BaseTimeEntity {

    private static final int EMPLOYEE_NUMBER_MAX_LENGTH = 20;
    private static final int NAME_MAX_LENGTH = 50;
    private static final int POSITION_MAX_LENGTH = 30;
    private static final int WAREHOUSE_NAME_MAX_LENGTH = 50;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "employee_number", nullable = false, length = EMPLOYEE_NUMBER_MAX_LENGTH)
    private String employeeNumber;

    @Column(name = "name", nullable = false, length = NAME_MAX_LENGTH)
    private String name;

    @Column(name = "position", length = POSITION_MAX_LENGTH)
    private String position;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private Role role;

    @Enumerated(EnumType.STRING)
    @Column(name = "tenancy_type", nullable = false, length = 10)
    private TenancyType tenancyType;

    @Column(name = "warehouse_id")
    private Long warehouseId;

    @Column(name = "warehouse_name", nullable = false, length = WAREHOUSE_NAME_MAX_LENGTH)
    private String warehouseName;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    private UserStatus status;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    @Column(name = "created_by_user_id", updatable = false)
    private Long createdByUserId;

    @Builder
    private User(
            String employeeNumber,
            String name,
            String position,
            Role role,
            Long warehouseId,
            String warehouseName,
            Long createdByUserId
    ) {
        assignRoleAndTenancy(role, warehouseId, warehouseName);
        this.employeeNumber = employeeNumber;
        this.name = name;
        this.position = position;
        this.createdByUserId = createdByUserId;
        this.status = UserStatus.PENDING;
    }

    // 이름, 직책 변경 비즈니스 메서드
    // 이름 공백 정리와 빈 직책 null 처리는 요청 DTO로 책임 이관
    public void changeProfile(String name, String position) {
        this.name = name;
        this.position = position;
    }

    // 역할, 소속 변경 비즈니스 메서드
    // 역할 변경이 요구하는 소속 유형과 warehouseId 유무 검증
    public void changeRoleAndTenancy(Role role, Long warehouseId, String warehouseName) {
        assignRoleAndTenancy(role, warehouseId, warehouseName);
    }

    // 로그인 성공 기록 INACTIVE 계정은 로그인 불가능
    public void recordLogin(Instant loggedInAt) {
        if (!status.canLogin()) {
            throw new UserException(UserErrorCode.ACCOUNT_INACTIVE);
        }
        this.lastLoginAt = loggedInAt;
    }

    // 비밀번호 변경으로 인한 계정 활성화 메서드
    public void activate() {
        if (!status.canActivate()) {
            throw new UserException(UserErrorCode.INVALID_STATUS);
        }
        transitTo(UserStatus.ACTIVE);
    }

    // 계정 비활성화 비즈니스 로직 (PENDING, ACTIVE -> INACTIVE)
    public void deactivate() {
        if (!status.canDeactivate()) {
            throw new UserException(UserErrorCode.INVALID_STATUS);
        }
        transitTo(UserStatus.INACTIVE);
    }

    // INACTIVE 계정 재활성화
    // passwordChangeRequired가 true면 다음 로그인 때 비밀번호를 바꾸도록 PENDING으로 원복
    public void reactivate(boolean passwordChangeRequired) {
        if (!status.canReactivate()) {
            throw new UserException(UserErrorCode.INVALID_STATUS);
        }
        transitTo(passwordChangeRequired ? UserStatus.PENDING : UserStatus.ACTIVE);
    }

    // 관리자 비밀번호 초기화
    // ACTIVE는 PENDING, PENDING은 그대로, INACTIVE는 거부
    public void markPasswordReset() {
        if (!status.canResetPassword()) {
            throw new UserException(UserErrorCode.INVALID_STATUS);
        }
        if (status != UserStatus.PENDING) {
            transitTo(UserStatus.PENDING);
        }
    }

    // 일반적인 상태 전이 상태를 벗어나는 흐름을 막기위한 로직
    private void transitTo(UserStatus target) {
        if (!status.canTransitTo(target)) {
            throw new UserException(UserErrorCode.INVALID_STATUS);
        }
        this.status = target;
    }

    // 본사 역할은 소속 창고가 없어야 하고, 지점 역할은 소속 지점 창고가 있어야 함
    private void assignRoleAndTenancy(Role role, Long warehouseId, String warehouseName) {
        boolean hqWithWarehouse = role.isHq() && warehouseId != null;
        boolean branchWithoutWarehouse = role.isBranch() && warehouseId == null;
        if (hqWithWarehouse || branchWithoutWarehouse) {
            throw new UserException(UserErrorCode.ROLE_TENANCY_MISMATCH);
        }
        this.role = role;
        this.tenancyType = role.getTenancyType();
        this.warehouseId = warehouseId;
        this.warehouseName = warehouseName;
    }
}
