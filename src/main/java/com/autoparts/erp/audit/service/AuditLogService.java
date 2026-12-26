
package com.autoparts.erp.audit.service;

import java.util.List;
import java.util.Map;

import com.autoparts.erp.audit.model.AuditLog;
import com.autoparts.erp.common.dto.PageResponse;

import com.autoparts.erp.audit.dto.AuditMetadataResponse;
import java.time.LocalDate;
public interface AuditLogService {

    void log(
            String action,
            String entityType,
            String entityId,
            String description,
            Map<String, Object> oldValues,
            Map<String, Object> newValues
    );

    void logSystem(
            String systemIdentifier,
            String action,
            String entityType,
            String entityId,
            String description,
            Map<String, Object> oldValues,
            Map<String, Object> newValues
    );

    void logWithActor(
            String actorType,
            Long actorUserId,
            String actorUsername,
            String action,
            String entityType,
            String entityId,
            String description,
            Map<String, Object> oldValues,
            Map<String, Object> newValues
    );

    List<AuditLog> getRecentLogs(int limit, int offset);

    default PageResponse<AuditLog> findPaged(
        int page,
        int size,
        String search,
        String action,
        String entityType,
        String sortBy,
        String sortDir
    ) {
        return findPaged(page, size, search, action, entityType, null, null, null, sortBy, sortDir);
    }

    default PageResponse<AuditLog> findPaged(
        int page,
        int size,
        String search,
        String action,
        String entityType,
        String username,
        LocalDate fromDate,
        LocalDate toDate,
        String sortBy,
        String sortDir
    ) {
        return findPaged(page, size, search, action, entityType, username, null, fromDate, toDate, sortBy, sortDir);
    }

    PageResponse<AuditLog> findPaged(
        int page,
        int size,
        String search,
        String action,
        String entityType,
        String username,
        String entityId,
        LocalDate fromDate,
        LocalDate toDate,
        String sortBy,
        String sortDir
    );

    AuditMetadataResponse getMetadata();
}
