package com.smarttraffic.backend.services;

import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Reusable async email notification service.
 *
 * Handles three email types:
 *   - REGISTRATION  → welcome email after successful sign-up
 *   - LOGIN         → security alert after successful login
 *   - OTP           → 6-digit one-time password (delegated to OtpService)
 *
 * All methods are @Async — they fire and forget so API responses
 * are never delayed by SMTP latency.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class EmailNotificationService {

    private final JavaMailSender mailSender;

    @Value("${spring.mail.username}")
    private String fromEmail;

    private static final DateTimeFormatter DISPLAY_FMT =
            DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a");

    // ══════════════════════════════════════════════════════════
    // PUBLIC API
    // ══════════════════════════════════════════════════════════

    /**
     * Send registration welcome email.
     *
     * @param toEmail   recipient address
     * @param name      recipient display name
     * @param role      CITIZEN | OFFICER | ADMIN
     * @param registeredAt  timestamp of registration
     */
    @Async
    public void sendRegistrationEmail(String toEmail, String name,
                                      String role, LocalDateTime registeredAt) {
        try {
            send(toEmail,
                 "Welcome to Smart Traffic System — Registration Successful",
                 buildRegistrationBody(name, role, toEmail, registeredAt));
            log.info("[EMAIL] Registration email sent → {}", toEmail);
        } catch (Exception e) {
            log.warn("[EMAIL] Registration email failed for {}: {}", toEmail, e.getMessage());
        }
    }

    /**
     * Send login notification email.
     *
     * @param toEmail   recipient address
     * @param name      recipient display name
     * @param role      CITIZEN | OFFICER | ADMIN
     * @param loginAt   timestamp of login
     */
    @Async
    public void sendLoginEmail(String toEmail, String name,
                               String role, LocalDateTime loginAt) {
        try {
            send(toEmail,
                 "Smart Traffic System — Login Successful",
                 buildLoginBody(name, role, toEmail, loginAt));
            log.info("[EMAIL] Login email sent → {}", toEmail);
        } catch (Exception e) {
            log.warn("[EMAIL] Login email failed for {}: {}", toEmail, e.getMessage());
        }
    }

    /** Notify the registered vehicle owner that a camera violation is ready to pay. */
    @Async
    public void sendViolationPaymentEmail(String toEmail, String ownerName, String vehicleNumber,
                                          String violationType, java.math.BigDecimal fineAmount,
                                          String recommendation, String paymentUrl, LocalDateTime dueDate) {
        try {
            String due = dueDate.format(DateTimeFormatter.ofPattern("dd MMM yyyy"));
            String safeName = ownerName == null || ownerName.isBlank() ? "Vehicle owner" : ownerName;
            String recommendationSection = recommendation == null || recommendation.isBlank() ? "" : """
                    <div style="margin-top:24px;padding:18px 20px;background:#fffbeb;border:1px solid #fcd34d;border-radius:10px;color:#78350f">
                    <p style="margin:0 0 8px;font-weight:700;font-size:16px">&#9888; Safety Recommendation</p>
                    <p style="margin:0;line-height:1.55;font-size:14px">%s</p>
                    </div>
                    """.formatted(recommendation);
            send(toEmail, "Traffic violation recorded — payment required",
                    """
                    <html><body style="font-family:Arial,sans-serif;color:#172033">
                    <h2>Traffic violation recorded</h2>
                    <p>Dear %s,</p>
                    <p>A <strong>%s</strong> violation was recorded for vehicle <strong>%s</strong>.</p>
                    <p><strong>Fine amount:</strong> ₹%s<br><strong>Due date:</strong> %s</p>
                    <p><a href="%s" style="display:inline-block;background:#2563eb;color:#fff;padding:12px 18px;text-decoration:none;border-radius:6px">View violation and pay</a></p>
                    <p>Sign in with this email address to view evidence and complete payment.</p>
                    %s
                    <p style="margin-top:22px;font-weight:600;color:#334155">Drive safe. Follow traffic rules. Protect yourself and others.</p>
                    </body></html>
                    """.formatted(safeName, violationType, vehicleNumber, fineAmount, due, paymentUrl, recommendationSection));
            log.info("[EMAIL] Violation-payment email sent → {}", toEmail);
        } catch (Exception e) {
            // A mail outage must not roll back a valid enforcement record.
            log.warn("[EMAIL] Violation-payment email failed for {}: {}", toEmail, e.getMessage());
        }
    }

    @Async
    public void sendMissingVehicleEmail(String toEmail, String subject, String message) {
        try { send(toEmail, subject, "<html><body style=\"font-family:Arial,sans-serif\"><h2>Smart Traffic System</h2><p>" + message + "</p></body></html>"); }
        catch (Exception e) { log.warn("[EMAIL] Missing-vehicle email failed for {}: {}", toEmail, e.getMessage()); }
    }

    // ══════════════════════════════════════════════════════════
    // SMTP DISPATCH
    // ══════════════════════════════════════════════════════════

    private void send(String to, String subject, String htmlBody) throws Exception {
        MimeMessage msg = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(msg, true, "UTF-8");
        helper.setFrom(fromEmail, "Smart Traffic System 🚦");
        helper.setTo(to);
        helper.setSubject(subject);
        helper.setText(htmlBody, true);
        mailSender.send(msg);
    }

    // ══════════════════════════════════════════════════════════
    // HTML TEMPLATES
    // ══════════════════════════════════════════════════════════

    /** Role badge colour */
    private String roleColor(String role) {
        return switch (role.toUpperCase()) {
            case "ADMIN"   -> "#f59e0b";
            case "OFFICER" -> "#3b82f6";
            default        -> "#10b981";   // CITIZEN — green
        };
    }

    /** Role display label */
    private String roleLabel(String role) {
        return switch (role.toUpperCase()) {
            case "ADMIN"   -> "Administrator";
            case "OFFICER" -> "Police Officer";
            default        -> "Citizen";
        };
    }

    // ── Registration email ────────────────────────────────────
    private String buildRegistrationBody(String name, String role,
                                         String email, LocalDateTime at) {
        String color = roleColor(role);
        String label = roleLabel(role);
        String ts    = at.format(DISPLAY_FMT);

        return """
            <!DOCTYPE html>
            <html lang="en">
            <head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>Registration Successful</title></head>
            <body style="margin:0;padding:0;background:#0f172a;font-family:'Segoe UI',Inter,sans-serif">
              <table width="100%%" cellpadding="0" cellspacing="0" style="background:#0f172a;padding:40px 16px">
                <tr><td align="center">
                  <table width="520" cellpadding="0" cellspacing="0"
                         style="background:#1e293b;border-radius:20px;
                                border:1px solid rgba(99,102,241,0.25);
                                box-shadow:0 25px 50px rgba(0,0,0,0.5);overflow:hidden">

                    <!-- Header -->
                    <tr>
                      <td style="background:linear-gradient(135deg,#4f46e5 0%%,#7c3aed 100%%);
                                 padding:36px 40px;text-align:center">
                        <div style="font-size:44px;margin-bottom:10px">🚦</div>
                        <h1 style="margin:0;color:#fff;font-size:22px;font-weight:700;
                                   letter-spacing:-0.3px">Smart Traffic System</h1>
                        <p style="margin:6px 0 0;color:rgba(255,255,255,0.75);font-size:13px">
                          Official Notification
                        </p>
                      </td>
                    </tr>

                    <!-- Body -->
                    <tr>
                      <td style="padding:40px">

                        <!-- Greeting -->
                        <p style="margin:0 0 6px;color:#94a3b8;font-size:13px;
                                  text-transform:uppercase;letter-spacing:1px">Welcome aboard</p>
                        <h2 style="margin:0 0 24px;color:#f1f5f9;font-size:24px;font-weight:700">
                          Hi, %s 👋
                        </h2>

                        <!-- Success banner -->
                        <div style="background:rgba(16,185,129,0.1);border:1px solid rgba(16,185,129,0.3);
                                    border-radius:12px;padding:18px 20px;margin-bottom:28px;
                                    display:flex;align-items:center;gap:12px">
                          <span style="font-size:24px">✅</span>
                          <div>
                            <p style="margin:0;color:#34d399;font-size:15px;font-weight:600">
                              Registration Successful
                            </p>
                            <p style="margin:4px 0 0;color:#64748b;font-size:12px">
                              Your account has been created and is ready to use
                            </p>
                          </div>
                        </div>

                        <!-- Details card -->
                        <div style="background:#0f172a;border-radius:12px;
                                    border:1px solid rgba(99,102,241,0.2);overflow:hidden;
                                    margin-bottom:28px">
                          <div style="padding:12px 20px;background:rgba(99,102,241,0.1);
                                      border-bottom:1px solid rgba(99,102,241,0.15)">
                            <p style="margin:0;color:#a5b4fc;font-size:11px;
                                      text-transform:uppercase;letter-spacing:1px;font-weight:600">
                              Account Details
                            </p>
                          </div>
                          %s
                        </div>

                        <!-- CTA -->
                        <div style="text-align:center;margin-bottom:28px">
                          <a href="http://localhost:3000/login"
                             style="display:inline-block;background:linear-gradient(135deg,#4f46e5,#7c3aed);
                                    color:#fff;text-decoration:none;padding:14px 40px;border-radius:10px;
                                    font-size:14px;font-weight:600;letter-spacing:0.3px;
                                    box-shadow:0 4px 15px rgba(99,102,241,0.4)">
                            Login to Your Account →
                          </a>
                        </div>

                        <!-- Footer note -->
                        <p style="margin:0;color:#475569;font-size:12px;text-align:center;
                                  line-height:1.6">
                          If you did not create this account, please ignore this email<br>
                          or contact support immediately.
                        </p>

                      </td>
                    </tr>

                    <!-- Footer -->
                    <tr>
                      <td style="padding:20px 40px;background:#0f172a;
                                 border-top:1px solid rgba(99,102,241,0.15);text-align:center">
                        <p style="margin:0;color:#334155;font-size:11px">
                          © 2024 Smart Traffic System · Automated Notification · Do not reply
                        </p>
                      </td>
                    </tr>

                  </table>
                </td></tr>
              </table>
            </body>
            </html>
            """.formatted(
                name,
                buildDetailRows(new String[][]{
                    {"👤", "Full Name",   name},
                    {"📧", "Email",       email},
                    {"🎭", "Role",        "<span style=\"display:inline-block;padding:3px 10px;" +
                                          "background:" + color + "22;color:" + color + ";" +
                                          "border-radius:20px;font-size:11px;font-weight:600\">" +
                                          label + "</span>"},
                    {"🕐", "Registered",  ts},
                    {"🌐", "Platform",    "Smart Traffic Web App"}
                })
            );
    }

    // ── Login email ───────────────────────────────────────────
    private String buildLoginBody(String name, String role,
                                  String email, LocalDateTime at) {
        String color = roleColor(role);
        String label = roleLabel(role);
        String ts    = at.format(DISPLAY_FMT);

        return """
            <!DOCTYPE html>
            <html lang="en">
            <head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>Login Successful</title></head>
            <body style="margin:0;padding:0;background:#0f172a;font-family:'Segoe UI',Inter,sans-serif">
              <table width="100%%" cellpadding="0" cellspacing="0" style="background:#0f172a;padding:40px 16px">
                <tr><td align="center">
                  <table width="520" cellpadding="0" cellspacing="0"
                         style="background:#1e293b;border-radius:20px;
                                border:1px solid rgba(16,185,129,0.25);
                                box-shadow:0 25px 50px rgba(0,0,0,0.5);overflow:hidden">

                    <!-- Header -->
                    <tr>
                      <td style="background:linear-gradient(135deg,#064e3b 0%%,#065f46 100%%);
                                 padding:36px 40px;text-align:center">
                        <div style="font-size:44px;margin-bottom:10px">🔐</div>
                        <h1 style="margin:0;color:#fff;font-size:22px;font-weight:700;
                                   letter-spacing:-0.3px">Smart Traffic System</h1>
                        <p style="margin:6px 0 0;color:rgba(255,255,255,0.75);font-size:13px">
                          Security Notification
                        </p>
                      </td>
                    </tr>

                    <!-- Body -->
                    <tr>
                      <td style="padding:40px">

                        <!-- Greeting -->
                        <p style="margin:0 0 6px;color:#94a3b8;font-size:13px;
                                  text-transform:uppercase;letter-spacing:1px">Login Alert</p>
                        <h2 style="margin:0 0 24px;color:#f1f5f9;font-size:24px;font-weight:700">
                          Hi, %s 👋
                        </h2>

                        <!-- Success banner -->
                        <div style="background:rgba(16,185,129,0.1);border:1px solid rgba(16,185,129,0.3);
                                    border-radius:12px;padding:18px 20px;margin-bottom:28px">
                          <div style="display:flex;align-items:center;gap:12px">
                            <span style="font-size:24px">✅</span>
                            <div>
                              <p style="margin:0;color:#34d399;font-size:15px;font-weight:600">
                                Login Successful
                              </p>
                              <p style="margin:4px 0 0;color:#64748b;font-size:12px">
                                A new session was started on your account
                              </p>
                            </div>
                          </div>
                        </div>

                        <!-- Details card -->
                        <div style="background:#0f172a;border-radius:12px;
                                    border:1px solid rgba(16,185,129,0.2);overflow:hidden;
                                    margin-bottom:28px">
                          <div style="padding:12px 20px;background:rgba(16,185,129,0.08);
                                      border-bottom:1px solid rgba(16,185,129,0.15)">
                            <p style="margin:0;color:#6ee7b7;font-size:11px;
                                      text-transform:uppercase;letter-spacing:1px;font-weight:600">
                              Session Details
                            </p>
                          </div>
                          %s
                        </div>

                        <!-- Security warning -->
                        <div style="background:rgba(239,68,68,0.08);
                                    border:1px solid rgba(239,68,68,0.25);
                                    border-radius:12px;padding:18px 20px;margin-bottom:28px">
                          <div style="display:flex;gap:12px;align-items:flex-start">
                            <span style="font-size:20px;flex-shrink:0">⚠️</span>
                            <div>
                              <p style="margin:0 0 4px;color:#fca5a5;font-size:13px;font-weight:600">
                                Security Notice
                              </p>
                              <p style="margin:0;color:#94a3b8;font-size:12px;line-height:1.6">
                                If this wasn't you, your account may be compromised.<br>
                                <strong style="color:#f87171">Please contact support immediately</strong>
                                and change your password.
                              </p>
                            </div>
                          </div>
                        </div>

                        <!-- Footer note -->
                        <p style="margin:0;color:#475569;font-size:12px;text-align:center;
                                  line-height:1.6">
                          This is an automated security notification.<br>
                          You received this because a login occurred on your account.
                        </p>

                      </td>
                    </tr>

                    <!-- Footer -->
                    <tr>
                      <td style="padding:20px 40px;background:#0f172a;
                                 border-top:1px solid rgba(16,185,129,0.15);text-align:center">
                        <p style="margin:0;color:#334155;font-size:11px">
                          © 2024 Smart Traffic System · Automated Notification · Do not reply
                        </p>
                      </td>
                    </tr>

                  </table>
                </td></tr>
              </table>
            </body>
            </html>
            """.formatted(
                name,
                buildDetailRows(new String[][]{
                    {"📧", "Account Email", email},
                    {"🎭", "Role",          "<span style=\"display:inline-block;padding:3px 10px;" +
                                            "background:" + color + "22;color:" + color + ";" +
                                            "border-radius:20px;font-size:11px;font-weight:600\">" +
                                            label + "</span>"},
                    {"🕐", "Login Time",    ts},
                    {"🌐", "Platform",      "Smart Traffic Web App"},
                    {"📍", "Source",        "Web Browser"}
                })
            );
    }

    // ── Shared detail-row builder ─────────────────────────────
    /**
     * rows format: { icon, label, value }
     * value may contain raw HTML (e.g. role badge span)
     */
    private String buildDetailRows(String[][] rows) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < rows.length; i++) {
            String bg = (i % 2 == 0)
                    ? "background:rgba(15,23,42,0.6)"
                    : "background:rgba(15,23,42,0.3)";
            sb.append("""
                <div style="padding:14px 20px;%s;
                            border-bottom:1px solid rgba(99,102,241,0.08);
                            display:flex;justify-content:space-between;align-items:center">
                  <span style="color:#64748b;font-size:12px">
                    %s &nbsp;%s
                  </span>
                  <span style="color:#e2e8f0;font-size:13px;font-weight:500;
                               text-align:right;max-width:260px">%s</span>
                </div>
                """.formatted(bg, rows[i][0], rows[i][1], rows[i][2]));
        }
        return sb.toString();
    }
}
