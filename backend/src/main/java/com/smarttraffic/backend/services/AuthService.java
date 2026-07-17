package com.smarttraffic.backend.services;

import com.smarttraffic.backend.dto.*;
import com.smarttraffic.backend.models.mysql.Admin;
import com.smarttraffic.backend.models.mysql.Officer;
import com.smarttraffic.backend.models.mysql.OtpCode;
import com.smarttraffic.backend.models.mysql.PoliceStation;
import com.smarttraffic.backend.models.mysql.User;
import com.smarttraffic.backend.repositories.mysql.AdminRepository;
import com.smarttraffic.backend.repositories.mysql.OfficerRepository;
import com.smarttraffic.backend.repositories.mysql.PoliceStationRepository;
import com.smarttraffic.backend.repositories.mysql.UserRepository;
import com.smarttraffic.backend.security.JwtUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository              userRepo;
    private final AdminRepository             adminRepo;
    private final OfficerRepository           officerRepo;
    private final PoliceStationRepository     stationRepo;
    private final PasswordEncoder             passwordEncoder;
    private final JwtUtil                     jwtUtil;
    private final OtpService                  otpService;
    private final LogService                  logService;
    private final EmailNotificationService    emailService;   // ← notification emails

    // ══════════════════════════════════════════════════════════
    // CITIZEN — REGISTER  (saves unverified, sends OTP to email)
    // POST /auth/register
    // ══════════════════════════════════════════════════════════
    public ApiResponse<String> register(RegisterRequest req) {
        if (userRepo.existsByEmail(req.getEmail())) {
            return ApiResponse.error("Email already registered");
        }
        User user = User.builder()
                .name(req.getName())
                .email(req.getEmail())
                .password(passwordEncoder.encode(req.getPassword()))
                .phone(req.getPhone())
                .aadhaar(req.getAadhaar())
                .isVerified(false)   // activated only after OTP verification
                .build();
        user = userRepo.save(user);

        // Send OTP for email verification (stored in otp_store — NOT users table)
        otpService.createAndSend(user.getEmail(), OtpCode.UserType.CITIZEN, user.getId().toString());

        // Send welcome notification email (async)
        emailService.sendRegistrationEmail(
                user.getEmail(), user.getName(), "CITIZEN", LocalDateTime.now());

        logService.log("REGISTER", req.getEmail(), "CITIZEN", "users", req.getEmail(),
                Map.of("action", "otp_sent_for_verification"));

        return ApiResponse.ok(
                "OTP sent to " + req.getEmail() + ". Verify to activate your account.", null);
    }

    // ══════════════════════════════════════════════════════════
    // CITIZEN — VERIFY REGISTRATION OTP  → activates account
    // POST /auth/verify-otp
    // ══════════════════════════════════════════════════════════
    public ApiResponse<String> verifyRegistrationOtp(String email, String otp) {
        User user = userRepo.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("User not found"));
        if (user.isVerified()) {
            return ApiResponse.error("Account already verified. Please login.");
        }
        otpService.verifyAndConsume(email, OtpCode.UserType.CITIZEN, otp);
        user.setVerified(true);
        userRepo.save(user);
        logService.log("EMAIL_VERIFIED", email, "CITIZEN", "users", email, Map.of());
        return ApiResponse.ok("Account verified successfully. You can now login.", null);
    }

    // ══════════════════════════════════════════════════════════
    // CITIZEN — LOGIN  (email + password → JWT)
    // POST /auth/citizen/login
    // ══════════════════════════════════════════════════════════
    public ApiResponse<AuthResponse> citizenLogin(LoginRequest req) {
        User user = userRepo.findByEmail(req.getEmail()).orElse(null);
        if (user == null || !passwordEncoder.matches(req.getPassword(), user.getPassword())) {
            return ApiResponse.error("Invalid email or password");
        }
        if (!user.isVerified()) {
            return ApiResponse.error("Account not verified. Check your email for the OTP.");
        }
        String token = jwtUtil.generateToken(user.getEmail(),
                Map.of("role", "CITIZEN", "id", user.getId().toString()));

        emailService.sendLoginEmail(user.getEmail(), user.getName(), "CITIZEN", LocalDateTime.now());
        logService.log("LOGIN", user.getId().toString(), "CITIZEN",
                "users", user.getEmail(), Map.of("method", "PASSWORD"));

        return ApiResponse.ok("Login successful", AuthResponse.builder()
                .token(token).role("CITIZEN")
                .name(user.getName()).id(user.getId().toString()).build());
    }

    // ══════════════════════════════════════════════════════════
    // ADMIN — LOGIN (email + password, no OTP)
    // POST /auth/admin/login
    // ══════════════════════════════════════════════════════════
    public ApiResponse<AuthResponse> adminLogin(LoginRequest req) {
        if (req.getPassword() == null || req.getPassword().isBlank()) {
            return ApiResponse.error("Password is required for admin login");
        }
        Admin admin = adminRepo.findByEmail(req.getEmail()).orElse(null);
        if (admin == null || !passwordEncoder.matches(req.getPassword(), admin.getPassword())) {
            return ApiResponse.error("Invalid admin credentials");
        }
        String token = jwtUtil.generateToken(admin.getEmail(),
                Map.of("role", "ADMIN", "customId", admin.getCustomId()));

        // Send login notification email (async)
        emailService.sendLoginEmail(
                admin.getEmail(), admin.getName(), "ADMIN", LocalDateTime.now());

        logService.log("ADMIN_LOGIN", admin.getCustomId(), "ADMIN",
                "admin", admin.getEmail(), Map.of());
        return ApiResponse.ok("Admin login successful", AuthResponse.builder()
                .token(token).role("ADMIN")
                .name(admin.getName()).id(admin.getCustomId()).build());
    }

    // ══════════════════════════════════════════════════════════
    // POLICE — LOGIN STEP 1: Validate identity → send OTP to email
    // POST /auth/police/login
    // All 3 must match DB: email + officerId + stationId
    // ══════════════════════════════════════════════════════════
    public ApiResponse<AuthResponse> policeLoginStep1(PoliceLoginRequest req) {

        // Look up officer by email
        Officer officer = officerRepo.findByEmail(req.getEmail().trim()).orElse(null);
        if (officer == null) {
            return ApiResponse.error("No officer found with this email address");
        }

        // Validate Officer ID matches
        if (!req.getOfficerId().trim().equalsIgnoreCase(officer.getOfficerId())) {
            return ApiResponse.error("Officer ID does not match the registered record");
        }

        // Validate Station ID matches
        if (!req.getStationId().trim().equalsIgnoreCase(officer.getStationId())) {
            return ApiResponse.error("Station ID does not match the registered record");
        }

        if (!officer.isActive()) {
            return ApiResponse.error("Officer account is inactive. Contact admin.");
        }

        // All 3 matched — send OTP to officer's email
        otpService.createAndSend(officer.getEmail(), OtpCode.UserType.OFFICER, officer.getOfficerId());

        logService.log("POLICE_LOGIN_OTP_SENT", officer.getOfficerId(), "OFFICER",
                "officers", officer.getEmail(), Map.of(
                        "stationId", officer.getStationId()
                ));

        return ApiResponse.ok(
                "OTP sent to " + maskEmail(officer.getEmail()) + ". Valid for 5 minutes.",
                AuthResponse.builder()
                        .otpRequired(true)
                        .id(officer.getOfficerId())
                        .build());
    }

    // ══════════════════════════════════════════════════════════
    // POLICE — LOGIN STEP 2: Verify OTP → JWT
    // POST /auth/police/verify-otp
    // ══════════════════════════════════════════════════════════
    public ApiResponse<AuthResponse> policeLoginStep2(OtpVerifyRequest req) {
        Officer officer = officerRepo.findByEmail(req.getEmail()).orElse(null);
        if (officer == null) {
            return ApiResponse.error("No officer found with this email address");
        }

        // Validate against otp_codes table — marks OTP as used
        otpService.verifyAndConsume(officer.getEmail(), OtpCode.UserType.OFFICER, req.getOtp());

        // Fetch station jurisdiction to embed in JWT
        PoliceStation station = stationRepo.findByStationId(officer.getStationId()).orElse(null);
        String jurisdiction = station != null && station.getJurisdiction() != null
                ? station.getJurisdiction() : "";

        String token = jwtUtil.generateToken(officer.getOfficerId(),
                Map.of("role",         "OFFICER",
                       "stationId",    officer.getStationId(),
                       "officerId",    officer.getOfficerId(),
                       "jurisdiction", jurisdiction));

        // Send login notification email to officer (async)
        emailService.sendLoginEmail(
                officer.getEmail(), officer.getName(), "OFFICER", LocalDateTime.now());

        logService.log("LOGIN", officer.getOfficerId(), "OFFICER",
                "officers", officer.getOfficerId(), Map.of("method", "OTP"));

        return ApiResponse.ok("Login successful", AuthResponse.builder()
                .token(token)
                .role("OFFICER")
                .name(officer.getName())
                .id(officer.getOfficerId())
                .build());
    }

    // ══════════════════════════════════════════════════════════
    // CITIZEN — FORGOT PASSWORD STEP 1: send reset OTP
    // POST /auth/citizen/forgot-password
    // ══════════════════════════════════════════════════════════
    public ApiResponse<String> forgotPassword(String email) {
        User user = userRepo.findByEmail(email).orElse(null);
        // Generic response to prevent email enumeration
        if (user == null) {
            return ApiResponse.ok("If an account exists for this email, a reset OTP has been sent.", null);
        }
        otpService.createAndSend(email, OtpCode.UserType.CITIZEN, user.getId().toString());
        logService.log("PASSWORD_RESET_REQUESTED", user.getId().toString(), "CITIZEN",
                "users", email, Map.of());
        return ApiResponse.ok("OTP sent to " + maskEmail(email) + ". Valid for 5 minutes.", null);
    }

    // ══════════════════════════════════════════════════════════
    // CITIZEN — FORGOT PASSWORD STEP 2: verify OTP + set new password
    // POST /auth/citizen/reset-password
    // ══════════════════════════════════════════════════════════
    public ApiResponse<String> resetPassword(String email, String otp, String newPassword) {
        if (newPassword == null || newPassword.length() < 6) {
            return ApiResponse.error("Password must be at least 6 characters");
        }
        if (!newPassword.matches("^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[@$!%*?&#])[A-Za-z\\d@$!%*?&#]{6,}$")) {
            return ApiResponse.error("Password must have min 6 chars, 1 uppercase, 1 lowercase, 1 digit, 1 special char");
        }
        User user = userRepo.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("User not found"));
        otpService.verifyAndConsume(email, OtpCode.UserType.CITIZEN, otp);
        user.setPassword(passwordEncoder.encode(newPassword));
        userRepo.save(user);
        logService.log("PASSWORD_RESET", user.getId().toString(), "CITIZEN",
                "users", email, Map.of());
        return ApiResponse.ok("Password reset successfully. You can now login.", null);
    }

    // ── Helper ────────────────────────────────────────────────
    private String maskEmail(String email) {
        int at = email.indexOf('@');
        if (at <= 2) return email;
        return email.substring(0, 2) + "****" + email.substring(at);
    }
}
