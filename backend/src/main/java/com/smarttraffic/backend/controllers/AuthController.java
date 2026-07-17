package com.smarttraffic.backend.controllers;

import com.smarttraffic.backend.dto.*;
import com.smarttraffic.backend.services.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping({"/api/auth", "/auth"})
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    // ══════════════════════════════════════════════════════════
    // CITIZEN — REGISTER  (saves unverified, sends email OTP)
    // POST /auth/register
    // ══════════════════════════════════════════════════════════
    @PostMapping("/register")
    public ResponseEntity<?> register(@Valid @RequestBody RegisterRequest req) {
        return ResponseEntity.ok(authService.register(req));
    }

    // ══════════════════════════════════════════════════════════
    // CITIZEN — VERIFY OTP  (activates account)
    // POST /auth/verify-otp  { "email": "...", "otp": "..." }
    // ══════════════════════════════════════════════════════════
    @PostMapping("/verify-otp")
    public ResponseEntity<?> verifyRegistrationOtp(@RequestBody Map<String, String> body) {
        return ResponseEntity.ok(
                authService.verifyRegistrationOtp(body.get("email"), body.get("otp")));
    }

    // ══════════════════════════════════════════════════════════
    // CITIZEN — FORGOT PASSWORD STEP 1: Send reset OTP
    // POST /auth/citizen/forgot-password  { "email": "..." }
    // ══════════════════════════════════════════════════════════
    @PostMapping("/citizen/forgot-password")
    public ResponseEntity<?> forgotPassword(@RequestBody Map<String, String> body) {
        String email = body.get("email");
        if (email == null || email.isBlank())
            return ResponseEntity.badRequest().body(ApiResponse.error("Email is required"));
        return ResponseEntity.ok(authService.forgotPassword(email.trim().toLowerCase()));
    }

    // ══════════════════════════════════════════════════════════
    // CITIZEN — FORGOT PASSWORD STEP 2: Verify OTP + set new password
    // POST /auth/citizen/reset-password
    // { "email": "...", "otp": "...", "newPassword": "..." }
    // ══════════════════════════════════════════════════════════
    @PostMapping("/citizen/reset-password")
    public ResponseEntity<?> resetPassword(@RequestBody Map<String, String> body) {
        return ResponseEntity.ok(authService.resetPassword(
                body.get("email"), body.get("otp"), body.get("newPassword")));
    }

    // ══════════════════════════════════════════════════════════
    // CITIZEN — LOGIN  (email + password → JWT)
    // POST /auth/citizen/login
    // ══════════════════════════════════════════════════════════
    @PostMapping("/citizen/login")
    public ResponseEntity<?> citizenLogin(@Valid @RequestBody LoginRequest req) {
        return ResponseEntity.ok(authService.citizenLogin(req));
    }
    @PostMapping("/admin/login")
    public ResponseEntity<?> adminLogin(@Valid @RequestBody LoginRequest req) {
        return ResponseEntity.ok(authService.adminLogin(req));
    }

    // ══════════════════════════════════════════════════════════
    // POLICE — STEP 1: Validate identity → send OTP
    // POST /auth/police/login
    // ══════════════════════════════════════════════════════════
    @PostMapping("/police/login")
    public ResponseEntity<?> policeLoginStep1(@Valid @RequestBody PoliceLoginRequest req) {
        return ResponseEntity.ok(authService.policeLoginStep1(req));
    }

    // ══════════════════════════════════════════════════════════
    // POLICE — STEP 2: Verify OTP → JWT
    // POST /auth/police/verify-otp
    // ══════════════════════════════════════════════════════════
    @PostMapping("/police/verify-otp")
    public ResponseEntity<?> policeLoginStep2(@Valid @RequestBody OtpVerifyRequest req) {
        return ResponseEntity.ok(authService.policeLoginStep2(req));
    }
}
