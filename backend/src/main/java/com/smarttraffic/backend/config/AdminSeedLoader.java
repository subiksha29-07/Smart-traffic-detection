package com.smarttraffic.backend.config;

import com.smarttraffic.backend.models.mysql.Admin;
import com.smarttraffic.backend.repositories.mysql.AdminRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
@Order(1)
@RequiredArgsConstructor
@Slf4j
public class AdminSeedLoader implements CommandLineRunner {

    private final AdminRepository adminRepo;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) {
        if (adminRepo.count() == 0) {
            Admin admin = Admin.builder()
                    .id(1)
                    .customId("A101")
                    .name("System Admin")
                    .email("admin@traffic.com")
                    .password(passwordEncoder.encode("Admin@123"))
                    .build();
            adminRepo.save(admin);
            log.info("Default admin created: admin@traffic.com / Admin@123");
        }
    }
}
