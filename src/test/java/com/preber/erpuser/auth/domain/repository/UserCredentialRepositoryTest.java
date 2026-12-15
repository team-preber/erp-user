package com.preber.erpuser.auth.domain.repository;

import static com.preber.erpuser.user.domain.fixture.UserFixture.hqStaff;
import static org.assertj.core.api.Assertions.assertThat;

import com.preber.erpcommon.querydsl.autoconfigure.ErpQuerydslAutoConfiguration;
import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import com.preber.erpuser.auth.domain.UserCredential;
import com.preber.erpuser.global.config.JpaAuditingConfig;
import com.preber.erpuser.user.domain.User;
import com.preber.erpuser.user.domain.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@EnablePostgresTestContainer
@ImportAutoConfiguration(ErpQuerydslAutoConfiguration.class)
@Import(JpaAuditingConfig.class)
@ActiveProfiles("test")
class UserCredentialRepositoryTest {

    // BCrypt 해시 형태(60자)의 테스트 값
    private static final String PASSWORD_HASH = "$2a$10$" + "a".repeat(53);

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserCredentialRepository userCredentialRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    @DisplayName("users.id를 PK로 저장하고, 처음에는 비밀번호 변경이 필요하다")
    void savesWithUserIdAsPrimaryKey() {
        User user = userRepository.save(hqStaff("E0001"));
        userCredentialRepository.save(UserCredential.builder()
                .userId(user.getId())
                .passwordHash(PASSWORD_HASH)
                .build());
        entityManager.flush();
        entityManager.clear();

        UserCredential found = userCredentialRepository.findById(user.getId()).orElseThrow();

        assertThat(found.getPasswordHash()).isEqualTo(PASSWORD_HASH);
        assertThat(found.isPasswordChangeRequired()).isTrue();
        assertThat(found.getUpdatedAt()).isNotNull();
    }

    @Test
    @DisplayName("V2 시드 ADMIN의 자격 증명이 함께 들어 있다")
    void seedsAdminCredential() {
        Long adminId = userRepository.findByEmployeeNumber("ADMIN").orElseThrow().getId();

        UserCredential credential = userCredentialRepository.findById(adminId).orElseThrow();

        assertThat(credential.isPasswordChangeRequired()).isTrue();
        assertThat(credential.getPasswordHash()).startsWith("$2");
    }
}
