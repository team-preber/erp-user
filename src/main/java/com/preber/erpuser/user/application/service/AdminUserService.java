package com.preber.erpuser.user.application.service;

import com.preber.erpuser.auth.domain.UserCredential;
import com.preber.erpuser.auth.domain.repository.UserCredentialRepository;
import com.preber.erpuser.auth.infra.password.TemporaryPasswordGenerator;
import com.preber.erpuser.user.api.dto.request.CreateUserRequest;
import com.preber.erpuser.user.api.dto.response.CreateUserResponse;
import com.preber.erpuser.user.domain.Role;
import com.preber.erpuser.user.domain.User;
import com.preber.erpuser.user.domain.repository.UserRepository;
import com.preber.erpuser.user.exception.UserErrorCode;
import com.preber.erpuser.user.exception.UserException;
import com.preber.erpuser.user.infra.warehouse.BranchWarehouseVerifier;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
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

    private final UserRepository userRepository;
    private final UserCredentialRepository userCredentialRepository;
    private final BranchWarehouseVerifier branchWarehouseVerifier;
    private final TemporaryPasswordGenerator temporaryPasswordGenerator;
    private final PasswordEncoder passwordEncoder;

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
