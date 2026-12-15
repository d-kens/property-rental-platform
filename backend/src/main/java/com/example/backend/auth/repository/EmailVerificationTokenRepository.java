package com.example.backend.auth.repository;

import com.example.backend.auth.entity.EmailVerificationToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface EmailVerificationTokenRepository extends JpaRepository<EmailVerificationToken, Long> {

    Optional<EmailVerificationToken> findByTokenHash(String tokenHash);

    @Query("""
            select t.createdAt from EmailVerificationToken t
            where t.user.id = :userId and t.createdAt > :since
            order by t.createdAt desc
            """)
    List<LocalDateTime> findSentTimes(@Param("userId") Long userId, @Param("since") LocalDateTime since);
}
