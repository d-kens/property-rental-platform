package com.example.backend.auth.repository;

import com.example.backend.auth.entity.PasswordResetToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long> {

    Optional<PasswordResetToken> findByTokenHash(String tokenHash);

    @Modifying
    @Query("""
            update PasswordResetToken t
            set t.usedAt = :usedAt
            where t.id = :id and t.usedAt is null
            """)
    int markUsedIfUnused(@Param("id") Long id, @Param("usedAt") LocalDateTime usedAt);

    @Modifying
    @Query("""
            update PasswordResetToken t
            set t.usedAt = :usedAt
            where t.user.id = :userId and t.usedAt is null
            """)
    int markAllUsedByUserId(@Param("userId") Long userId, @Param("usedAt") LocalDateTime usedAt);

    @Query("""
            select t.createdAt from PasswordResetToken t
            where t.user.id = :userId and t.createdAt > :since
            order by t.createdAt desc
            """)
    List<LocalDateTime> findSentTimes(@Param("userId") Long userId, @Param("since") LocalDateTime since);
}
