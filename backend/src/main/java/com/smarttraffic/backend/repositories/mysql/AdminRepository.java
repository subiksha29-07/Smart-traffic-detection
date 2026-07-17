package com.smarttraffic.backend.repositories.mysql;

import com.smarttraffic.backend.models.mysql.Admin;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface AdminRepository extends JpaRepository<Admin, Integer> {
    Optional<Admin> findByEmail(String email);
}
