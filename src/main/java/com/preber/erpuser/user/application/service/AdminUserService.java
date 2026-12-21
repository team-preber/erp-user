package com.preber.erpuser.user.application.service;

import com.preber.erpcommon.web.request.PageRequestFactory;
import com.preber.erpcommon.web.request.SortParser;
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
import com.preber.erpuser.user.domain.Role;
import com.preber.erpuser.user.domain.User;
import com.preber.erpuser.user.domain.UserStatus;
import com.preber.erpuser.user.domain.repository.LoginHistoryRepository;
import com.preber.erpuser.user.domain.repository.UserRepository;
import com.preber.erpuser.user.domain.repository.UserSortField;
import com.preber.erpuser.user.exception.UserErrorCode;
import com.preber.erpuser.user.exception.UserException;
import com.preber.erpuser.user.infra.warehouse.BranchWarehouseVerifier;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관리자 사용자 관리
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminUserService {

    // 본사 역할의 소속 표시명. 시드 ADMIN(V2)과 같은 값
    static final String HQ_WAREHOUSE_NAME = "본사";
    // US-03 sort를 생략하면 최근 등록 순
    private static final String DEFAULT_SORT = "createdAt,desc";
    // US-06 size를 생략하면 5건. 최대값(20) 검증은 컨트롤러가 맡는다.
    static final int DEFAULT_LOGIN_HISTORY_SIZE = 5;

    private final UserRepository userRepository;
    private final UserCredentialRepository userCredentialRepository;
    private final LoginHistoryRepository loginHistoryRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final BranchWarehouseVerifier branchWarehouseVerifier;
    private final TemporaryPasswordGenerator temporaryPasswordGenerator;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    /**
     * US-03 사용자 목록
     * 허용하지 않는 정렬 필드나 방향은 SortParser가 400 SORT_NOT_ALLOWED로 거부한다.
     */
    public PageResponse<UserSummaryResponse> search(UserSearchRequest request) {
        String sort = request.sort() == null || request.sort().isBlank() ? DEFAULT_SORT : request.sort();
        SortSpec<UserSortField> sortSpec = SortParser.parse(sort, UserSortField.class, UserSortField.CREATED_AT);
        return PageResponse.from(userRepository
                .search(request.toCondition(), sortSpec, PageRequestFactory.of(request.page(), request.size()))
                .map(UserSummaryResponse::from));
    }

    /**
     * US-05 사용자 상세
     * 비밀번호 변경 시각은 자격 증명에서 읽는다.
     */
    public UserDetailResponse getUser(Long userId) {
        return toDetail(findUser(userId));
    }

    /**
     * US-06 사용자 로그인 기록 (최신순)
     */
    public List<LoginHistoryResponse> getLoginHistories(Long userId, Integer size) {
        if (!userRepository.existsById(userId)) {
            throw new UserException(UserErrorCode.USER_NOT_FOUND);
        }
        int limit = size == null ? DEFAULT_LOGIN_HISTORY_SIZE : size;
        return loginHistoryRepository.findByUserIdOrderByLoggedInAtDescIdDesc(userId, Limit.of(limit)).stream()
                .map(LoginHistoryResponse::from)
                .toList();
    }

    /**
     * US-04 사용자 등록
     * 1. 사번 중복 확인 (409 DUPLICATE_EMPLOYEE_NUMBER)
     * 2. 역할과 warehouseId 조합 확인 (400 ROLE_TENANCY_MISMATCH). Inventory를 부르기 전에 거름
     * 3. 지점 역할이면 Inventory에서 활성 지점 창고인지 확인하고 창고명을 스냅샷 (400 INVALID_TENANCY, 503)
     * 4. PENDING 사용자 + 임시 비밀번호(BCrypt) 자격 증명 저장. 원문은 응답으로 한 번만 전달
     */
    @Transactional
    public CreateUserResponse create(CreateUserRequest request, Long requesterId) {
        if (userRepository.existsByEmployeeNumber(request.employeeNumber())) {
            throw new UserException(UserErrorCode.DUPLICATE_EMPLOYEE_NUMBER);
        }
        String warehouseName = resolveWarehouseName(request.role(), request.warehouseId());

        User user = saveUser(User.builder()
                .employeeNumber(request.employeeNumber())
                .name(request.name())
                .position(request.position())
                .role(request.role())
                .warehouseId(request.warehouseId())
                .warehouseName(warehouseName)
                .createdByUserId(requesterId)
                .build());

        String temporaryPassword = temporaryPasswordGenerator.generate();
        userCredentialRepository.save(UserCredential.builder()
                .userId(user.getId())
                .passwordHash(passwordEncoder.encode(temporaryPassword))
                .build());

        return CreateUserResponse.of(user, temporaryPassword);
    }

    /**
     * US-07 사용자 수정. 보낸 필드만 바꾼다.
     * 1. 수정 후 역할과 소속 창고를 정한다. 지점 역할인데 창고를 보내지 않으면 지금 소속 지점을 유지
     * 2. 마지막 활성 ADMIN을 ADMIN이 아닌 역할로 바꾸면 거부 (409 LAST_ADMIN)
     * 3. 소속 지점이 바뀔 때만 Inventory에서 활성 지점 창고인지 확인하고 창고명을 다시 스냅샷 (400 INVALID_TENANCY, 503)
     * 4. 바뀐 역할과 소속은 대상자의 Access Token 재발급(AU-02) 때 반영되므로 토큰은 폐기하지 않는다.
     */
    @Transactional
    public UserDetailResponse update(Long userId, UpdateUserRequest request) {
        User user = findUser(userId);

        Role role = request.role() == null ? user.getRole() : request.role();
        Long warehouseId = resolveWarehouseId(user, role, request.warehouseId());
        if (role != Role.ADMIN) {
            validateNotLastActiveAdmin(user);
        }
        String warehouseName = resolveWarehouseNameOnUpdate(user, role, warehouseId);
        user.changeRoleAndTenancy(role, warehouseId, warehouseName);

        String name = request.name() == null ? user.getName() : request.name();
        String position = resolvePosition(user, request.position());
        user.changeProfile(name, position);

        // updatedAt을 응답에 담기 위해 바로 반영
        userRepository.flush();
        return toDetail(user);
    }

    /**
     * US-08 사용자 비활성화
     * 1. 자기 자신은 거부 (409 CANNOT_DEACTIVATE_SELF)
     * 2. 이미 INACTIVE면 거부 (409 INVALID_STATUS)
     * 3. 마지막 활성 ADMIN이면 거부 (409 LAST_ADMIN)
     * 4. INACTIVE로 바꾸고 대상자의 Refresh Token을 모두 폐기. 발급된 Access Token은 만료까지 유효
     */
    @Transactional
    public UserStatusResponse deactivate(Long userId, Long requesterId) {
        if (userId.equals(requesterId)) {
            throw new UserException(UserErrorCode.CANNOT_DEACTIVATE_SELF);
        }
        User user = findUser(userId);
        if (!user.getStatus().canDeactivate()) {
            throw new UserException(UserErrorCode.INVALID_STATUS);
        }
        validateNotLastActiveAdmin(user);

        user.deactivate();
        revokeRefreshTokens(user);
        return UserStatusResponse.from(user);
    }

    /**
     * US-09 사용자 활성화
     * INACTIVE만 활성화한다 (아니면 409 INVALID_STATUS).
     * 비밀번호 변경이 필요한 계정은 PENDING, 아니면 ACTIVE로 돌아간다.
     */
    @Transactional
    public UserStatusResponse activate(Long userId) {
        User user = findUser(userId);
        user.reactivate(findCredential(userId).isPasswordChangeRequired());
        return UserStatusResponse.from(user);
    }

    /**
     * US-10 비밀번호 초기화
     * 1. 자기 자신은 거부 (409 CANNOT_RESET_SELF). 본인은 AU-04 비밀번호 변경 사용
     * 2. 새 임시 비밀번호(BCrypt)를 저장하고 변경 필요 상태로 둠
     * 3. ACTIVE는 PENDING, PENDING과 INACTIVE는 그대로
     * 4. 대상자의 Refresh Token을 모두 폐기. 임시 비밀번호 원문은 응답으로 한 번만 전달
     */
    @Transactional
    public ResetPasswordResponse resetPassword(Long userId, Long requesterId) {
        if (userId.equals(requesterId)) {
            throw new UserException(UserErrorCode.CANNOT_RESET_SELF);
        }
        User user = findUser(userId);
        UserCredential credential = findCredential(userId);

        String temporaryPassword = temporaryPasswordGenerator.generate();
        credential.resetPassword(passwordEncoder.encode(temporaryPassword));
        user.markPasswordReset();
        revokeRefreshTokens(user);
        return ResetPasswordResponse.of(user, temporaryPassword);
    }

    // 벌크 UPDATE가 영속성 컨텍스트를 비우므로(clearAutomatically) 엔티티 변경 뒤 마지막에 호출한다.
    // 앞의 변경은 flushAutomatically로 먼저 반영된다.
    private void revokeRefreshTokens(User user) {
        refreshTokenRepository.revokeAllByUserId(user.getId(), clock.instant());
    }

    // 모든 사용자는 등록 때 자격 증명이 함께 저장되므로, 없으면 데이터 오류
    private UserCredential findCredential(Long userId) {
        return userCredentialRepository.findById(userId)
                .orElseThrow(() -> new IllegalStateException("자격 증명이 없는 사용자입니다. userId=" + userId));
    }

    private UserDetailResponse toDetail(User user) {
        Instant passwordChangedAt = userCredentialRepository.findById(user.getId())
                .map(UserCredential::getPasswordChangedAt)
                .orElse(null);
        return UserDetailResponse.of(user, passwordChangedAt);
    }

    // 본사 역할은 창고 없음 (보낸 값이 있으면 그대로 두어 ROLE_TENANCY_MISMATCH로 거부)
    // 지점 역할은 보낸 창고, 없으면 지금 소속 지점 (본사에서 바꾸는 경우는 null이라 ROLE_TENANCY_MISMATCH)
    private Long resolveWarehouseId(User user, Role role, Long requestedWarehouseId) {
        if (requestedWarehouseId != null || role.isHq()) {
            return requestedWarehouseId;
        }
        return user.getWarehouseId();
    }

    // 활성 ADMIN이 ADMIN 역할을 잃거나 비활성화되면 남는 활성 ADMIN이 있어야 한다.
    // ADMIN이 아니거나 이미 INACTIVE인 ADMIN은 활성 ADMIN 수에 들지 않으므로 검사하지 않는다.
    private void validateNotLastActiveAdmin(User user) {
        if (user.getRole() != Role.ADMIN || user.getStatus() == UserStatus.INACTIVE) {
            return;
        }
        if (userRepository.countByRoleAndStatusNot(Role.ADMIN, UserStatus.INACTIVE) <= 1) {
            throw new UserException(UserErrorCode.LAST_ADMIN);
        }
    }

    // 역할과 창고 조합을 먼저 확인해 잘못된 요청은 Inventory를 부르지 않음
    // 소속 지점이 그대로면 기존 스냅샷을 유지
    private String resolveWarehouseNameOnUpdate(User user, Role role, Long warehouseId) {
        boolean sameBranch = role.isBranch() && Objects.equals(warehouseId, user.getWarehouseId());
        if (sameBranch) {
            return user.getWarehouseName();
        }
        return resolveWarehouseName(role, warehouseId);
    }

    // null이면 유지, 빈 문자열이면 직책을 지움
    private String resolvePosition(User user, String requestedPosition) {
        if (requestedPosition == null) {
            return user.getPosition();
        }
        return requestedPosition.isEmpty() ? null : requestedPosition;
    }

    private User findUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new UserException(UserErrorCode.USER_NOT_FOUND));
    }

    // 본사 역할은 warehouseId 없이 '본사', 지점 역할은 Inventory에서 확인한 창고명
    private String resolveWarehouseName(Role role, Long warehouseId) {
        if (role.isHq()) {
            if (warehouseId != null) {
                throw new UserException(UserErrorCode.ROLE_TENANCY_MISMATCH);
            }
            return HQ_WAREHOUSE_NAME;
        }
        if (warehouseId == null) {
            throw new UserException(UserErrorCode.ROLE_TENANCY_MISMATCH);
        }
        return branchWarehouseVerifier.verify(warehouseId).name();
    }

    // 중복 확인 후 같은 사번이 동시에 등록되면 유니크 제약(UK_USERS_EMPLOYEE_NUMBER)에 걸림
    // 바로 flush해서 그 경우도 409로 응답
    private User saveUser(User user) {
        try {
            return userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {
            throw new UserException(UserErrorCode.DUPLICATE_EMPLOYEE_NUMBER);
        }
    }
}
