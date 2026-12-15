package com.preber.erpuser.user.domain.repository;

import static com.preber.erpuser.user.domain.fixture.UserFixture.hqStaff;
import static org.assertj.core.api.Assertions.assertThat;

import com.preber.erpcommon.querydsl.autoconfigure.ErpQuerydslAutoConfiguration;
import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import com.preber.erpuser.global.config.JpaAuditingConfig;
import com.preber.erpuser.user.domain.LoginHistory;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Limit;
import org.springframework.test.context.ActiveProfiles;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@EnablePostgresTestContainer
@ImportAutoConfiguration(ErpQuerydslAutoConfiguration.class)
@Import(JpaAuditingConfig.class)
@ActiveProfiles("test")
class LoginHistoryRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-12-14T01:00:00Z");

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private LoginHistoryRepository loginHistoryRepository;

    @Autowired
    private EntityManager entityManager;

    private void saveHistory(Long userId, Instant loggedInAt) {
        loginHistoryRepository.save(LoginHistory.builder()
                .userId(userId)
                .loggedInAt(loggedInAt)
                .ipAddress("203.0.113.10")
                .userAgent("Mozilla/5.0")
                .build());
    }

    @Test
    @DisplayName("한 사용자의 로그인 기록을 최신순으로 limit 개수만큼 가져온다")
    void findsLatestHistoriesOfUser() {
        Long userId = userRepository.save(hqStaff("E0001")).getId();
        Long otherUserId = userRepository.save(hqStaff("E0002")).getId();
        saveHistory(userId, NOW.minusSeconds(120));
        saveHistory(userId, NOW);
        saveHistory(userId, NOW.minusSeconds(60));
        saveHistory(otherUserId, NOW.plusSeconds(60));
        entityManager.flush();
        entityManager.clear();

        List<LoginHistory> histories =
                loginHistoryRepository.findByUserIdOrderByLoggedInAtDescIdDesc(userId, Limit.of(2));

        assertThat(histories)
                .extracting(LoginHistory::getLoggedInAt)
                .containsExactly(NOW, NOW.minusSeconds(60));
    }
}
