package com.smarttraffic.backend.repositories.mongodb;

import com.smarttraffic.backend.models.mongodb.Evidence;
import org.springframework.data.mongodb.repository.MongoRepository;
import java.util.List;

public interface EvidenceRepository extends MongoRepository<Evidence, String> {
    List<Evidence> findByViolationId(String violationId);
    List<Evidence> findByVehicleNumber(String vehicleNumber);
    List<Evidence> findTop30ByOrderByCapturedAtDesc();
    long countByAiStatus(String aiStatus);
    long countByReviewStatus(String reviewStatus);
}
