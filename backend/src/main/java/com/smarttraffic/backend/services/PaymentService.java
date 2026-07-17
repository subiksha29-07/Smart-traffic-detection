package com.smarttraffic.backend.services;

import com.smarttraffic.backend.dto.ApiResponse;
import com.smarttraffic.backend.models.mysql.PaidFine;
import com.smarttraffic.backend.models.mysql.Payment;
import com.smarttraffic.backend.models.mysql.UnpaidFine;
import com.smarttraffic.backend.models.mysql.User;
import com.smarttraffic.backend.models.mysql.Violation;
import com.smarttraffic.backend.repositories.mysql.PaidFineRepository;
import com.smarttraffic.backend.repositories.mysql.PaymentRepository;
import com.smarttraffic.backend.repositories.mysql.UnpaidFineRepository;
import com.smarttraffic.backend.repositories.mysql.UserRepository;
import com.smarttraffic.backend.repositories.mysql.ViolationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PaymentService {

    private final PaymentRepository paymentRepo;
    private final ViolationRepository violationRepo;
    private final UserRepository userRepo;
    private final PaidFineRepository paidFineRepo;
    private final UnpaidFineRepository unpaidFineRepo;
    private final LogService logService;

    public ApiResponse<Payment> payFine(Long violationId, String method, Long userId) {
        Violation violation = violationRepo.findById(violationId)
                .orElseThrow(() -> new RuntimeException("Violation not found"));

        if (violation.getPaymentStatus() == Violation.PaymentStatus.PAID) {
            return ApiResponse.error("Fine already paid");
        }

        if (violation.getPaymentStatus() == Violation.PaymentStatus.NOT_PAID
                || violation.getDueDate().isBefore(LocalDateTime.now())) {
            moveToUnpaidIfNeeded(violation);
            return ApiResponse.error("Due date passed. This case has been forwarded to the police station.");
        }

        User user = userRepo.findById(userId).orElseThrow(() -> new RuntimeException("User not found"));
        String txnId = "TXN" + UUID.randomUUID().toString().substring(0, 10).toUpperCase();

        Payment payment = Payment.builder()
                .violation(violation)
                .user(user)
                .amount(violation.getFineAmount())
                .paymentMethod(Payment.PaymentMethod.valueOf(method))
                .transactionId(txnId)
                .status(Payment.PaymentStatus.SUCCESS)
                .paidAt(LocalDateTime.now())
                .build();
        payment = paymentRepo.save(payment);

        violation.setPaymentStatus(Violation.PaymentStatus.PAID);
        violationRepo.save(violation);
        archivePaidFine(violation, txnId, payment.getPaidAt());

        logService.log("PAYMENT_MADE", userId.toString(), "CITIZEN", "payments", txnId,
                Map.of("violationId", violationId.toString(), "amount", violation.getFineAmount().toString()));

        // Clear the violation notification so the banner disappears on the citizen dashboard
        logService.markViolationNotificationsPaid(userId.toString(), violationId.toString());

        return ApiResponse.ok("Payment successful. Transaction ID: " + txnId, payment);
    }

    private void archivePaidFine(Violation violation, String transactionId, LocalDateTime paidAt) {
        if (paidFineRepo.existsByViolationId(violation.getId())) return;

        PaidFine fine = PaidFine.builder()
                .violationId(violation.getId())
                .vehicleNumber(violation.getVehicleNumber())
                .ownerName(violation.getOwnerName())
                .ownerEmail(violation.getOwnerEmail())
                .violationType(violation.getViolationType())
                .fineAmount(violation.getFineAmount())
                .location(violation.getLocation())
                .dueDate(violation.getDueDate())
                .violationDate(violation.getViolationDate())
                .paidAt(paidAt)
                .transactionId(transactionId)
                .build();
        paidFineRepo.save(fine);
    }

    private void moveToUnpaidIfNeeded(Violation violation) {
        violation.setPaymentStatus(Violation.PaymentStatus.NOT_PAID);
        violationRepo.save(violation);

        if (unpaidFineRepo.existsByViolationId(violation.getId())) return;

        UnpaidFine fine = UnpaidFine.builder()
                .violationId(violation.getId())
                .vehicleNumber(violation.getVehicleNumber())
                .ownerName(violation.getOwnerName())
                .ownerEmail(violation.getOwnerEmail())
                .violationType(violation.getViolationType())
                .fineAmount(violation.getFineAmount())
                .location(violation.getLocation())
                .dueDate(violation.getDueDate())
                .violationDate(violation.getViolationDate())
                .movedAt(LocalDateTime.now())
                .build();
        unpaidFineRepo.save(fine);
    }
}
