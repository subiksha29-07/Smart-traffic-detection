package com.smarttraffic.backend.services;

import com.smarttraffic.backend.models.mongodb.ActivityLog;
import com.smarttraffic.backend.repositories.mongodb.ActivityLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.List;

@Service
@RequiredArgsConstructor
public class LogService {

    private final ActivityLogRepository logRepo;

    public void log(String action, String actorId, String actorRole,
                    String targetEntity, String targetId, Map<String, Object> details) {
        ActivityLog log = ActivityLog.builder()
                .action(action)
                .actorId(actorId)
                .actorRole(actorRole)
                .targetEntity(targetEntity)
                .targetId(targetId)
                .details(details)
                .build();
        logRepo.save(log);
        System.out.printf("[LOG] %s | %s(%s) | %s:%s%n",
                action, actorRole, actorId, targetEntity, targetId);
    }

    public List<ActivityLog> getNotificationsForCitizen(String userId) {
        return logRepo.findByActorIdOrderByTimestampDesc(userId).stream()
                .filter(log -> "VIOLATION_NOTIFICATION".equals(log.getAction()))
                .filter(log -> {
                    if (log.getDetails() == null) return true;
                    // filter out paid notifications
                    Object paid = log.getDetails().get("paid");
                    if (Boolean.TRUE.equals(paid) || "true".equals(String.valueOf(paid))) return false;
                    // filter out read notifications (handles both Boolean true and String "true")
                    Object read = log.getDetails().get("read");
                    if (Boolean.TRUE.equals(read) || "true".equals(String.valueOf(read))) return false;
                    return true;
                })
                .toList();
    }

    public void markViolationNotificationsRead(String userId) {
        logRepo.findByActorIdOrderByTimestampDesc(userId).stream()
                .filter(log -> "VIOLATION_NOTIFICATION".equals(log.getAction()))
                .filter(log -> log.getDetails() != null)
                .forEach(log -> {
                    log.getDetails().put("read", "true");
                    logRepo.save(log);
                });
    }

    public void markViolationNotificationsPaid(String userId, String violationId) {
        logRepo.findByActorIdOrderByTimestampDesc(userId).stream()
                .filter(log -> "VIOLATION_NOTIFICATION".equals(log.getAction()))
                .filter(log -> log.getDetails() != null && violationId.equals(String.valueOf(log.getDetails().get("violationId"))))
                .forEach(log -> {
                    log.getDetails().put("paid", "true");
                    logRepo.save(log);
                });
    }
}
