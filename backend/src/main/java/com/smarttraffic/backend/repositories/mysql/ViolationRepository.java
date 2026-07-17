package com.smarttraffic.backend.repositories.mysql;

import com.smarttraffic.backend.models.mysql.Violation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface ViolationRepository extends JpaRepository<Violation, Long> {

    List<Violation> findByVehicleNumber(String vehicleNumber);

    long countByVehicleNumberAndViolationType(String vehicleNumber, String violationType);

    List<Violation> findByPaymentStatus(Violation.PaymentStatus status);

    /** All pending violations past their due date (for scheduler handoff). */
    @Query("SELECT v FROM Violation v WHERE v.paymentStatus = 'PENDING' AND v.dueDate < :now")
    List<Violation> findOverdue(@Param("now") LocalDateTime now);

    /** Citizen view: violations for a vehicle */
    List<Violation> findByVehicleNumberAndPaymentStatusIn(
            String vehicleNumber, List<Violation.PaymentStatus> statuses);

    long countByPaymentStatus(Violation.PaymentStatus status);

    @Query("SELECT v.violationType, COUNT(v) FROM Violation v GROUP BY v.violationType")
    List<Object[]> countByViolationType();

    @Query("SELECT HOUR(v.violationDate), COUNT(v) FROM Violation v GROUP BY HOUR(v.violationDate)")
    List<Object[]> countByHour();

    @Query("SELECT v FROM Violation v WHERE v.vehicleNumber = :vn AND v.violationType = :vt AND v.violationDate > :after")
    List<Violation> findDuplicates(@Param("vn") String vn, @Param("vt") String vt,
                                    @Param("after") LocalDateTime after);

    @Query("SELECT v FROM Violation v WHERE v.vehicleNumber = :vn AND v.violationType = :vt " +
            "AND v.violationDate >= :dayStart AND v.violationDate < :nextDayStart")
    List<Violation> findDailyDuplicates(@Param("vn") String vn, @Param("vt") String vt,
                                        @Param("dayStart") LocalDateTime dayStart,
                                        @Param("nextDayStart") LocalDateTime nextDayStart);

    @Query("SELECT v FROM Violation v WHERE v.vehicleNumber = :vn AND v.violationType = :vt " +
            "AND v.location = :location AND v.violationDate > :after")
    List<Violation> findRecentCameraDuplicates(@Param("vn") String vn, @Param("vt") String vt,
                                                @Param("location") String location,
                                                @Param("after") LocalDateTime after);

    @Query("SELECT v FROM Violation v WHERE v.vehicleNumber = 'PENDING_IDENTIFICATION' " +
            "AND v.violationType = :vt AND v.location = :location AND v.violationDate > :after " +
            "ORDER BY v.violationDate DESC")
    List<Violation> findRecentPendingCameraViolations(@Param("vt") String vt,
                                                       @Param("location") String location,
                                                       @Param("after") LocalDateTime after);
}
