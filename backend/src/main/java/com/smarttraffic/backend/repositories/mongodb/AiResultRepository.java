package com.smarttraffic.backend.repositories.mongodb;

import com.smarttraffic.backend.models.mongodb.AiResult;
import org.springframework.data.mongodb.repository.MongoRepository;
import java.util.List;

public interface AiResultRepository extends MongoRepository<AiResult, String> {
    List<AiResult> findByVehicleNumber(String vehicleNumber);
    List<AiResult> findByEvidenceId(String evidenceId);
}
