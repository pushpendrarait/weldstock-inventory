package com.weldstock.repository;

import com.weldstock.entity.WeldAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WeldAuditLogRepository extends JpaRepository<WeldAuditLog, String> {
}
