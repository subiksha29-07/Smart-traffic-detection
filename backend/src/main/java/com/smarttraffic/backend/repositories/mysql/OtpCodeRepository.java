package com.smarttraffic.backend.repositories.mysql;

import com.smarttraffic.backend.models.mysql.OtpCode;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface OtpCodeRepository extends JpaRepository<OtpCode, Long> {

    /**
     * Find the latest valid (unused, unexpired) OTP for an email + userType.
     * Returns a List to avoid NonUniqueResultException when multiple rows exist
     * (e.g. after repeated resend requests). Caller takes the first element.
     */
    @Query("SELECT o FROM OtpCode o WHERE o.email = :email AND o.userType = :userType " +
           "AND o.used = false AND o.expiresAt > :now ORDER BY o.createdAt DESC")
    List<OtpCode> findValidOtps(
            @Param("email")    String email,
            @Param("userType") OtpCode.UserType userType,
            @Param("now")      LocalDateTime now);

    /**
     * Delete all OTPs for a given email + userType (called before issuing a new OTP).
     */
    @Modifying
    @Transactional
    @Query("DELETE FROM OtpCode o WHERE o.email = :email AND o.userType = :userType")
    void deleteAllForUser(
            @Param("email")    String email,
            @Param("userType") OtpCode.UserType userType);

    /**
     * Purge expired/used OTPs older than 1 hour (run by scheduler).
     */
    @Modifying
    @Transactional
    @Query("DELETE FROM OtpCode o WHERE o.expiresAt < :cutoff OR o.used = true")
    void deleteExpiredOrUsed(@Param("cutoff") LocalDateTime cutoff);
}
