package com.example.backend.auth.repository;

import com.example.backend.auth.entity.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    @Modifying
    @Query("""
            update RefreshToken t
            set t.revokedAt = :revokedAt
            where t.id = :id and t.revokedAt is null
            """)
    int revokeIfActive(@Param("id") Long id, @Param("revokedAt") LocalDateTime revokedAt);

    @Modifying
    @Query("""
            update RefreshToken t
            set t.revokedAt = :revokedAt
            where t.user.id = :userId and t.revokedAt is null
            """)
    int revokeAllByUserId(@Param("userId") Long userId, @Param("revokedAt") LocalDateTime revokedAt);

    @Modifying
    @Query("""
            update RefreshToken t
            set t.revokedAt = :revokedAt
            where t.sessionId = :sessionId and t.revokedAt is null
            """)
    int revokeAllBySessionId(@Param("sessionId") String sessionId, @Param("revokedAt") LocalDateTime revokedAt);
}
