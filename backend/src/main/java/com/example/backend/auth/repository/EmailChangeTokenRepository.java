package com.example.backend.auth.repository;

import com.example.backend.auth.entity.EmailChangeToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface EmailChangeTokenRepository extends JpaRepository<EmailChangeToken, Long> {

    Optional<EmailChangeToken> findByTokenHash(String tokenHash);

    @Modifying
    @Query("""
            update EmailChangeToken t
            set t.usedAt = :usedAt
            where t.id = :id and t.usedAt is null
            """)
    int markUsedIfUnused(@Param("id") Long id, @Param("usedAt") LocalDateTime usedAt);

    @Modifying
    @Query("""
            update EmailChangeToken t
            set t.usedAt = :usedAt
            where t.user.id = :userId and t.usedAt is null
            """)
    int markAllUsedByUserId(@Param("userId") Long userId, @Param("usedAt") LocalDateTime usedAt);

    @Query("""
            select t.createdAt from EmailChangeToken t
            where t.user.id = :userId and t.createdAt > :since
            order by t.createdAt desc
            """)
    List<LocalDateTime> findSentTimes(@Param("userId") Long userId, @Param("since") LocalDateTime since);

    @Query("""
            select t.newEmail from EmailChangeToken t
            where t.user.id = :userId and t.usedAt is null and t.expiresAt > :now
            """)
    Optional<String> findPendingEmail(@Param("userId") Long userId, @Param("now") LocalDateTime now);

    Optional<EmailChangeToken> findByUndoTokenHash(String undoTokenHash);

    @Modifying
    @Query("""
            update EmailChangeToken t
            set t.undoneAt = :undoneAt
            where t.id = :id and t.undoneAt is null
            """)
    int markUndoneIfNotUndone(@Param("id") Long id, @Param("undoneAt") LocalDateTime undoneAt);

    @Modifying
    @Query("""
            update EmailChangeToken t
            set t.undoneAt = :undoneAt
            where t.user.id = :userId and t.id > :id and t.undoneAt is null
            """)
    int markLaterChangesUndone(
            @Param("userId") Long userId, @Param("id") Long id, @Param("undoneAt") LocalDateTime undoneAt);

    @Query("""
            select count(t) > 0 from EmailChangeToken t
            where t.oldEmail = :email and t.undoneAt is null and t.undoExpiresAt > :now
            """)
    boolean isReserved(@Param("email") String email, @Param("now") LocalDateTime now);

    @Query("""
            select count(t) > 0 from EmailChangeToken t
            where t.oldEmail = :email and t.undoneAt is null and t.undoExpiresAt > :now and t.user.id <> :userId
            """)
    boolean isReservedByAnotherUser(
            @Param("email") String email, @Param("userId") Long userId, @Param("now") LocalDateTime now);
}
