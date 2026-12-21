package com.preber.erpuser.auth.domain.repository;

import com.preber.erpuser.auth.domain.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    // 재발급, 로그아웃
    // 쿠기 원문을 SHA-256으로 해싱한 값을 탐색
    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /**
     * RTR 교체
     * 미사용, 미폐기, 미만료인 토큰만 사용 처리하고 바뀐 행 수를 반환
     * 같은 토큰으로 요청 두 개가 동시에 와도 PostgreSQL 행 잠금 때문에 두 번째 UPDATE는 첫 번째 커밋을 기다린 뒤
     * WHERE 조건을 다시 평가해 0행이 된다.
     * 0이면 서비스가 used_at을 보고 유예(10초) 안인지 재사용인지 판단
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE RefreshToken t
            SET t.usedAt = :now
            WHERE t.id = :tokenId
              AND t.usedAt IS NULL
              AND t.revokedAt IS NULL
              AND t.expiresAt > :now
            """)
    int markUsedIfUsable(@Param("tokenId") Long tokenId, @Param("now") Instant now);

    /**
     * 재사용 감지 시 같은 계열 전체를 폐기
     * 이미 폐기된 토큰의 revoked_at은 바꾸지 않음
     * UPDATE가 최신 행을 대상으로 업데이트 할 수 있도록 변경 감지를 미리 flush
     * clearAutomatically 옵션을 통해 1차 캐시에 남은 리프레시 토큰 객체를 비움
     */
    @Modifying(flushAutomatically = true,
    clearAutomatically = true)
    @Query("""
    UPDATE RefreshToken t
    SET t.revokedAt = :now
    WHERE t.familyId = :familyId
    AND t.revokedAt IS NULL
    """)
    int revokeFamily(@Param("familyId") UUID familyId, @Param("now") Instant now);

    /**
     * 비밀번호 변경, 초기화, 계정 비활성화 시 사용자의 모든 토큰을 폐기
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE RefreshToken t
            SET t.revokedAt = :now
            WHERE t.userId = :userId
              AND t.revokedAt IS NULL
            """)
    int revokeAllByUserId(@Param("userId") Long userId, @Param("now") Instant now);
}
