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
        this.employeeNumber = requireText(employeeNumber, "employeeNumber", EMPLOYEE_NUMBER_MAX_LENGTH);
        this.name = requireText(name, "name", NAME_MAX_LENGTH);
        this.position = optionalText(position, "position", POSITION_MAX_LENGTH);
        assignRoleAndTenancy(role, warehouseId, warehouseName);
        this.createdByUserId = createdByUserId;
        this.status = UserStatus.PENDING;
    }

    // 이름, 직책 변경 비즈니스 메서드
    public void changeProfile(String name, String position) {
        this.name = requireText(name, "name", NAME_MAX_LENGTH);
        this.position = optionalText(position, "position", POSITION_MAX_LENGTH);
    }

    // 역할, 소속 변경 비즈니스 메서드
    // 역할 변경이 요구하는 소속 유형과 warehouseId 유무 검증
    public void changeRoleAndTenancy(Role role, Long warehouseId, String warehouseName) {
        assignRoleAndTenancy(role, warehouseId, warehouseName);
    }

    // 로그인 성공 기록 INACTIVE 계정은 로그인 불가능
    public void recordLogin(Instant loggedInAt) {
        if (status == UserStatus.INACTIVE) {
            throw new UserException(UserErrorCode.ACCOUNT_INACTIVE);
        }
        this.lastLoginAt = Objects.requireNonNull(loggedInAt, "loggedInAt must not be null");
    }

    // 비밀번호 변경으로 인한 계정 활성화 메서드
    public void activate() {
        if (!status.canActivate()) {
            throw new IllegalStateException("PENDING 상태에서만 활성화할 수 있습니다. status=" + status);
        }
        transitTo(UserStatus.ACTIVE);
    }

    // 계정 비활성화 비즈니스 로직
    public void deactivate() {
        if (status == UserStatus.INACTIVE) {
            throw new UserException(UserErrorCode.ACCOUNT_INACTIVE);
        }
        transitTo(UserStatus.INACTIVE);
    }

    /**
     * INACTIVE → ACTIVE 또는 PENDING.
     *
     * @param passwordChangeRequired true 면 다음 로그인 때 비밀번호 변경이 필요하도록 PENDING 으로 되돌린다.
     */
    public void reactivate(boolean passwordChangeRequired) {
        if (!status.canReactivate()) {
            throw new IllegalStateException("INACTIVE 상태에서만 재활성화할 수 있습니다. status=" + status);
        }
        transitTo(passwordChangeRequired ? UserStatus.PENDING : UserStatus.ACTIVE);
    }

    /** 관리자 비밀번호 초기화. ACTIVE → PENDING, PENDING 은 그대로, INACTIVE 는 거부. */
    public void markPasswordReset() {
        if (!status.canResetPassword()) {
            throw new IllegalStateException("비활성화된 계정의 비밀번호는 초기화할 수 없습니다. status=" + status);
        }
        if (status != UserStatus.PENDING) {
            transitTo(UserStatus.PENDING);
        }
    }

    private void transitTo(UserStatus target) {
        if (!status.canTransitTo(target)) {
            throw new IllegalStateException("허용되지 않은 상태 전이입니다. " + status + " -> " + target);
        }
        this.status = target;
    }

    private void assignRoleAndTenancy(Role role, Long warehouseId, String warehouseName) {
        Objects.requireNonNull(role, "role must not be null");
        if (role.isHq() && warehouseId != null) {
            throw new IllegalArgumentException("본사 역할(" + role + ")은 warehouseId 를 가질 수 없습니다.");
        }
        if (role.isBranch() && warehouseId == null) {
            throw new IllegalArgumentException("지점 역할(" + role + ")은 warehouseId 가 필요합니다.");
        }
        this.role = role;
        this.tenancyType = role.getTenancyType();
        this.warehouseId = warehouseId;
        this.warehouseName = requireText(warehouseName, "warehouseName", WAREHOUSE_NAME_MAX_LENGTH);
    }

    private static String requireText(String value, String field, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " 은(는) 비어 있을 수 없습니다.");
        }
        String trimmed = value.strip();
        if (trimmed.length() > maxLength) {
            throw new IllegalArgumentException(field + " 은(는) " + maxLength + "자를 넘을 수 없습니다.");
        }
        return trimmed;
    }

    private static String optionalText(String value, String field, int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return requireText(value, field, maxLength);
    }
}
