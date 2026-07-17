package com.smarttraffic.backend.services;

import com.smarttraffic.backend.models.mysql.OtpCode;
import com.smarttraffic.backend.repositories.mysql.OtpCodeRepository;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Handles OTP generation, persistence, email delivery, and verification.
 *
 * OTP is stored ONLY in the otp_store table.
 * It is NEVER stored in users / officers / admin tables.
 *
 * Each login attempt creates a new OTP row â€” previous unused OTPs
 * become stale naturally (findLatestValid picks the newest one).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class OtpService {

    private final OtpCodeRepository otpRepo;
    private final JavaMailSender    mailSender;

    @Value("${app.otp.expiry-minutes:5}")
    private int expiryMinutes;

    @Value("${app.otp.log-enabled:false}")
    private boolean otpLogEnabled;

    @Value("${spring.mail.username}")
    private String fromEmail;

    @Value("${spring.mail.password}")
    private String mailPassword;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter FMT =
            DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a");

    // â”€â”€ Generate 6-digit OTP â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
    public String generateOtp() {
        return String.format("%06d", 100000 + RANDOM.nextInt(900000));
    }

    // â”€â”€ Create + persist OTP record + send email â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
    @org.springframework.transaction.annotation.Transactional
    public String createAndSend(String email, OtpCode.UserType userType, String referenceId) {
        String otp = generateOtp();

        // Delete any existing OTPs for this user before creating a new one.
        // This prevents duplicate rows that cause NonUniqueResultException on verify.
        otpRepo.deleteAllForUser(email, userType);

        OtpCode record = OtpCode.builder()
                .email(email)
                .otp(otp)
                .userType(userType)
                .referenceId(referenceId)
                .expiresAt(LocalDateTime.now().plusMinutes(expiryMinutes))
                .build();
        otpRepo.save(record);

        if (otpLogEnabled) {
            log.warn("[OTP-DEV] OTP for {} [{}] is {}. Disable app.otp.log-enabled outside local debugging.",
                    email, userType, otp);
        }

        // Async email â€” fires without blocking the API response
        sendOtpEmail(email, otp, userType);
        return otp;
    }

    // â”€â”€ Verify OTP from DB â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
    /**
     * Verifies OTP and marks it as used (single-use).
     * Throws RuntimeException with a descriptive message on failure.
     */
    public void verifyAndConsume(String email, OtpCode.UserType userType, String providedOtp) {
        log.debug("[OTP] Verifying OTP for email={} userType={}", email, userType);

        OtpCode record = otpRepo.findValidOtps(email, userType, LocalDateTime.now())
                .stream().findFirst()
                .orElseThrow(() -> {
                    log.warn("[OTP] No valid OTP found for email={} userType={}", email, userType);
                    return new RuntimeException("OTP expired or not found. Please request a new one.");
                });

        log.debug("[OTP] Found OTP record id={} expiresAt={}", record.getId(), record.getExpiresAt());

        if (!record.getOtp().equals(providedOtp)) {
            log.warn("[OTP] Mismatch for email={} â€” provided OTP does not match stored OTP", email);
            throw new RuntimeException("Invalid OTP. Please check and try again.");
        }

        // Mark consumed immediately â€” single-use guarantee
        record.setUsed(true);
        otpRepo.save(record);
        log.info("[OTP] OTP verified and consumed for email={} userType={}", email, userType);
    }

    // OTP email dispatch
    public void sendOtpEmail(String toEmail, String otp, OtpCode.UserType userType) {
        validateMailConfiguration();
        try {
            MimeMessage msg = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(msg, true, "UTF-8");
            helper.setFrom(fromEmail, "Smart Traffic System");
            helper.setTo(toEmail);
            helper.setSubject("Smart Traffic System - Your OTP Code");
            helper.setText(buildOtpEmailBody(otp, userType), true);
            mailSender.send(msg);
            log.info("[EMAIL] OTP email sent to {}", toEmail);
        } catch (MailAuthenticationException e) {
            log.error("[EMAIL] Gmail authentication failed. Use a Gmail App Password, not the account password.", e);
            throw new RuntimeException("Gmail authentication failed. Check MAIL_USERNAME and Gmail App Password.");
        } catch (MailException e) {
            log.error("[EMAIL] SMTP send failed for {}", toEmail, e);
            throw new RuntimeException("OTP generated but email delivery failed. Check SMTP configuration and Gmail security settings.");
        } catch (Exception e) {
            log.error("[EMAIL] Unexpected OTP email failure for {}", toEmail, e);
            throw new RuntimeException("OTP email failed: " + e.getMessage());
        }
    }

    private void validateMailConfiguration() {
        if (fromEmail == null || fromEmail.isBlank()) {
            throw new RuntimeException("MAIL_USERNAME is not configured.");
        }
        if (mailPassword == null || mailPassword.isBlank()) {
            throw new RuntimeException("MAIL_PASSWORD is not configured. Use a Gmail App Password.");
        }
    }

    // â”€â”€ OTP HTML Email Template â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
    private String buildOtpEmailBody(String otp, OtpCode.UserType userType) {
        String role = switch (userType) {
            case CITIZEN -> "Citizen";
            case OFFICER -> "Police Officer";
            case ADMIN   -> "Administrator";
        };
        String ts = LocalDateTime.now().format(FMT);

        // Split OTP into individual digit spans for styled display
        StringBuilder digits = new StringBuilder();
        for (char c : otp.toCharArray()) {
            digits.append("""
                <span style="display:inline-flex;align-items:center;justify-content:center;
                             width:48px;height:60px;background:#1e293b;border-radius:10px;
                             border:1px solid rgba(99,102,241,0.4);
                             font-size:28px;font-weight:800;color:#a5b4fc;
                             margin:0 4px;letter-spacing:0">%c</span>
                """.formatted(c));
        }

        return """
            <!DOCTYPE html>
            <html lang="en">
            <head><meta charset="UTF-8">
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <title>Your OTP Code</title></head>
            <body style="margin:0;padding:0;background:#0f172a;
                         font-family:'Segoe UI',Inter,sans-serif">
              <table width="100%%" cellpadding="0" cellspacing="0"
                     style="background:#0f172a;padding:40px 16px">
                <tr><td align="center">
                  <table width="480" cellpadding="0" cellspacing="0"
                         style="background:#1e293b;border-radius:20px;
                                border:1px solid rgba(99,102,241,0.25);
                                box-shadow:0 25px 50px rgba(0,0,0,0.5);overflow:hidden">

                    <!-- Header -->
                    <tr>
                      <td style="background:linear-gradient(135deg,#312e81 0%%,#4c1d95 100%%);
                                 padding:32px 40px;text-align:center">
                        <h1 style="margin:0;color:#fff;font-size:20px;font-weight:700">
                          Smart Traffic System
                        </h1>
                        <p style="margin:5px 0 0;color:rgba(255,255,255,0.7);font-size:12px">
                          %s Verification &middot; One-Time Password
                        </p>
                      </td>
                    </tr>

                    <!-- Body -->
                    <tr>
                      <td style="padding:36px 40px">

                        <p style="margin:0 0 4px;color:#94a3b8;font-size:12px;
                                  text-transform:uppercase;letter-spacing:1px">
                          Your verification code
                        </p>
                        <h2 style="margin:0 0 28px;color:#f1f5f9;font-size:20px;font-weight:600">
                          Enter the OTP below to continue
                        </h2>

                        <!-- OTP digit boxes -->
                        <div style="text-align:center;margin:0 0 12px">
                          %s
                        </div>

                        <!-- Expiry note -->
                        <div style="text-align:center;margin-bottom:28px">
                          <span style="display:inline-block;background:rgba(99,102,241,0.12);
                                       border:1px solid rgba(99,102,241,0.25);
                                       border-radius:20px;padding:6px 18px;
                                       color:#a5b4fc;font-size:12px;font-weight:500">
                            Valid for <strong>%d minutes</strong> from %s &middot; Single use only
                          </span>
                        </div>

                        <!-- Security note -->
                        <div style="background:rgba(239,68,68,0.07);
                                    border:1px solid rgba(239,68,68,0.2);
                                    border-radius:10px;padding:14px 18px">
                          <p style="margin:0;color:#94a3b8;font-size:12px;line-height:1.6">
                            <strong style="color:#fca5a5">Never share this OTP</strong> with anyone.
                            Smart Traffic System will never ask for your OTP via phone or chat.
                            If you did not request this, please ignore this email.
                          </p>
                        </div>

                      </td>
                    </tr>

                    <!-- Footer -->
                    <tr>
                      <td style="padding:18px 40px;background:#0f172a;
                                 border-top:1px solid rgba(99,102,241,0.12);text-align:center">
                        <p style="margin:0;color:#334155;font-size:11px">
                          &copy; 2024 Smart Traffic System &middot; Automated Notification &middot; Do not reply
                        </p>
                      </td>
                    </tr>

                  </table>
                </td></tr>
              </table>
            </body>
            </html>
            """.formatted(role, digits.toString(), expiryMinutes, ts);
    }

    // â”€â”€ Scheduled OTP cleanup every 30 minutes â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
    @Scheduled(fixedRate = 1_800_000)
    public void cleanupExpiredOtps() {
        LocalDateTime cutoff = LocalDateTime.now().minusHours(1);
        otpRepo.deleteExpiredOrUsed(cutoff);
        log.debug("[OTP] Cleanup completed â€” removed expired/used records older than 1 hour");
    }
}
