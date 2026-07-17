package com.smarttraffic.backend.repositories.mongodb;

import com.smarttraffic.backend.models.mongodb.ActivityLog;
import org.springframework.data.mongodb.repository.MongoRepository;
import java.util.List;

public interface ActivityLogRepository extends MongoRepository<ActivityLog, String> {
    List<ActivityLog> findByActorIdOrderByTimestampDesc(String actorId);
    List<ActivityLog> findByActionOrderByTimestampDesc(String action);
    List<ActivityLog> findTop100ByOrderByTimestampDesc();
}
