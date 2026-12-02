package com.weldstock.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.weldstock.entity.WeldAuditLog;
import com.weldstock.repository.WeldAuditLogRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

@Service
public class AuditLogService {
    private static final Logger log = LoggerFactory.getLogger(AuditLogService.class);

    private final WeldAuditLogRepository auditLogRepository;
    private final ObjectMapper objectMapper;

    public AuditLogService(WeldAuditLogRepository auditLogRepository, ObjectMapper objectMapper) {
        this.auditLogRepository = auditLogRepository;
        this.objectMapper = objectMapper;
    }

    public void record(String action,
                       String actorUid,
                       String actorUsername,
                       String entityType,
                       String entityId,
                       Map<String, Object> details) {
        WeldAuditLog entry = new WeldAuditLog();
        entry.setLogId("log_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16));
        entry.setAction(action);
        entry.setActorUid(actorUid);
        entry.setActorUsername(actorUsername);
        entry.setEntityType(entityType);
        entry.setEntityId(entityId);
        entry.setDetailsJson(serializeDetails(details));
        entry.setCreatedAt(System.currentTimeMillis());
        auditLogRepository.save(entry);
    }

    private String serializeDetails(Map<String, Object> details) {
        if (details == null || details.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(details);
        } catch (JsonProcessingException e) {
            log.warn("Failed to serialize audit log details: {}", e.getMessage());
            return null;
        }
    }
}
