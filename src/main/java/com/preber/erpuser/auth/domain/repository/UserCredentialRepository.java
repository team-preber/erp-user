package com.preber.erpuser.auth.domain.repository;

import com.preber.erpuser.auth.domain.UserCredential;
import org.springframework.data.jpa.repository.JpaRepository;

// PK가 user.id 이므로 findById(userId)로 조회
public interface UserCredentialRepository extends JpaRepository<UserCredential, Long> {
}
