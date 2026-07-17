package com.smarttraffic.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.data.mongodb.repository.config.EnableMongoRepositories;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@EnableAsync   // enables async email dispatch so OTP requests return immediately
@EnableJpaRepositories(basePackages = "com.smarttraffic.backend.repositories.mysql")
@EnableMongoRepositories(basePackages = "com.smarttraffic.backend.repositories.mongodb")
public class SmartTrafficBackendApplication {
    public static void main(String[] args) {
        SpringApplication.run(SmartTrafficBackendApplication.class, args);
    }
}
