package com.autoparts.erp.printing.repositoryimpl;

import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.printing.dto.DocumentPrintMappingDto;
import com.autoparts.erp.printing.dto.DocumentPrintMappingRequest;
import com.autoparts.erp.printing.dto.PrintJobCreateRequest;
import com.autoparts.erp.printing.dto.PrintJobDto;
import com.autoparts.erp.printing.dto.PrintProfileDto;
import com.autoparts.erp.printing.dto.PrintProfileRequest;
import com.autoparts.erp.printing.dto.PrintTemplateDto;
import com.autoparts.erp.printing.dto.PrintTemplateRequest;
import com.autoparts.erp.printing.dto.PrinterDeviceDto;
import com.autoparts.erp.printing.dto.PrinterDeviceRequest;
import com.autoparts.erp.printing.repository.PrintingRepository;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class PrintingRepositoryImpl implements PrintingRepository {

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final NamedParameterJdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public PrintingRepositoryImpl(NamedParameterJdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    private final RowMapper<PrinterDeviceDto> printerMapper = (rs, rowNum) -> new PrinterDeviceDto(
            rs.getLong("id"),
            rs.getObject("uuid", UUID.class),
            rs.getString("printer_name"),
            rs.getString("system_printer_name"),
            rs.getString("printer_category"),
            rs.getString("connection_type"),
            readJsonMap(rs.getString("connection_config")),
            rs.getString("protocol"),
            rs.getString("workstation_id"),
            rs.getBoolean("is_default"),
            rs.getBoolean("is_enabled"),
            rs.getInt("assigned_document_count"),
            toInstant(rs.getTimestamp("last_detected_at")),
            toInstant(rs.getTimestamp("created_at")),
            toInstant(rs.getTimestamp("updated_at")),
            rs.getString("created_by"),
            rs.getString("updated_by")
    );

    private final RowMapper<PrintProfileDto> profileMapper = (rs, rowNum) -> new PrintProfileDto(
            rs.getLong("id"),
            rs.getObject("uuid", UUID.class),
            rs.getString("profile_name"),
            rs.getString("printer_category"),
            rs.getString("paper_size"),
            rs.getBigDecimal("paper_width"),
            rs.getBigDecimal("paper_height"),
            rs.getString("orientation"),
            rs.getBigDecimal("margin_top"),
            rs.getBigDecimal("margin_bottom"),
            rs.getBigDecimal("margin_left"),
            rs.getBigDecimal("margin_right"),
            rs.getInt("copies"),
            rs.getBigDecimal("scale"),
            rs.getString("encoding"),
            rs.getBoolean("cut_after_print"),
            rs.getBoolean("drawer_kick"),
            rs.getString("barcode_format"),
            rs.getBigDecimal("label_width"),
            rs.getBigDecimal("label_height"),
            rs.getBigDecimal("label_gap"),
            rs.getObject("dpi", Integer.class),
            rs.getString("header_text"),
            rs.getString("footer_text"),
            rs.getBoolean("is_system_default"),
            toInstant(rs.getTimestamp("created_at")),
            toInstant(rs.getTimestamp("updated_at"))
    );

    private final RowMapper<DocumentPrintMappingDto> mappingMapper = (rs, rowNum) -> new DocumentPrintMappingDto(
            rs.getLong("id"),
            rs.getObject("uuid", UUID.class),
            rs.getString("document_type"),
            rs.getObject("printer_device_id", Long.class),
            rs.getString("printer_name"),
            rs.getString("system_printer_name"),
            rs.getBoolean("printer_enabled"),
            rs.getLong("print_profile_id"),
            rs.getString("profile_name"),
            rs.getInt("default_copies"),
            rs.getBoolean("auto_print"),
            rs.getBoolean("require_preview"),
            rs.getBoolean("allow_manual_override"),
            rs.getBoolean("is_enabled"),
            toInstant(rs.getTimestamp("created_at")),
            toInstant(rs.getTimestamp("updated_at"))
    );

    private final RowMapper<PrintTemplateDto> templateMapper = (rs, rowNum) -> new PrintTemplateDto(
            rs.getLong("id"),
            rs.getObject("uuid", UUID.class),
            rs.getString("template_name"),
            rs.getString("document_type"),
            rs.getString("layout_type"),
            readJsonMap(rs.getString("template_config")),
            rs.getBoolean("is_default"),
            rs.getBoolean("is_enabled"),
            toInstant(rs.getTimestamp("created_at")),
            toInstant(rs.getTimestamp("updated_at"))
    );

    private final RowMapper<PrintJobDto> jobMapper = (rs, rowNum) -> new PrintJobDto(
            rs.getLong("id"),
            rs.getObject("uuid", UUID.class),
            rs.getString("document_type"),
            rs.getString("document_id"),
            rs.getString("document_number"),
            rs.getObject("printer_device_id", Long.class),
            rs.getString("printer_name_snapshot"),
            rs.getObject("print_profile_id", Long.class),
            rs.getString("profile_name_snapshot"),
            rs.getInt("copies"),
            rs.getString("execution_environment"),
            rs.getString("status"),
            rs.getString("error_message"),
            rs.getString("requested_by"),
            toInstant(rs.getTimestamp("requested_at")),
            toInstant(rs.getTimestamp("completed_at"))
    );

    private static final String PRINTER_SELECT = """
            SELECT d.*,
                   (SELECT COUNT(*)::int FROM document_print_mappings m WHERE m.printer_device_id = d.id AND m.is_enabled = TRUE) AS assigned_document_count
            FROM printer_devices d
            """;

    @Override
    public List<PrinterDeviceDto> findAllPrinters(String workstationId) {
        String sql = PRINTER_SELECT + """
                WHERE (CAST(:workstationId AS VARCHAR) IS NULL OR d.workstation_id IS NULL OR d.workstation_id = :workstationId)
                ORDER BY d.is_default DESC, LOWER(d.printer_name) ASC
                """;
        return jdbcTemplate.query(sql, new MapSqlParameterSource("workstationId", workstationId), printerMapper);
    }

    @Override
    public Optional<PrinterDeviceDto> findPrinterById(Long id) {
        String sql = PRINTER_SELECT + " WHERE d.id = :id";
        return jdbcTemplate.query(sql, new MapSqlParameterSource("id", id), printerMapper).stream().findFirst();
    }

    @Override
    public boolean existsPrinterName(String printerName, String workstationId, Long excludeId) {
        String sql = """
                SELECT COUNT(*) FROM printer_devices
                WHERE LOWER(printer_name) = LOWER(:printerName)
                  AND COALESCE(workstation_id, '') = COALESCE(CAST(:workstationId AS VARCHAR), '')
                  AND (CAST(:excludeId AS BIGINT) IS NULL OR id <> :excludeId)
                """;
        Integer count = jdbcTemplate.queryForObject(sql, new MapSqlParameterSource()
                .addValue("printerName", printerName)
                .addValue("workstationId", workstationId)
                .addValue("excludeId", excludeId), Integer.class);
        return count != null && count > 0;
    }

    @Override
    public PrinterDeviceDto createPrinter(PrinterDeviceRequest request, String username) {
        String sql = """
                INSERT INTO printer_devices (
                    printer_name, system_printer_name, printer_category, connection_type,
                    connection_config, protocol, workstation_id, is_default, is_enabled,
                    last_detected_at, created_by, updated_by
                ) VALUES (
                    :printerName, :systemPrinterName, :printerCategory, :connectionType,
                    CAST(:connectionConfig AS jsonb), :protocol, :workstationId, :isDefault, :isEnabled,
                    :lastDetectedAt, :username, :username
                )
                RETURNING id
                """;
        Long id = jdbcTemplate.queryForObject(sql, printerParams(request, username), Long.class);
        return findPrinterById(id).orElseThrow();
    }

    @Override
    public PrinterDeviceDto updatePrinter(Long id, PrinterDeviceRequest request, String username) {
        String sql = """
                UPDATE printer_devices
                SET printer_name = :printerName,
                    system_printer_name = :systemPrinterName,
                    printer_category = :printerCategory,
                    connection_type = :connectionType,
                    connection_config = CAST(:connectionConfig AS jsonb),
                    protocol = :protocol,
                    workstation_id = :workstationId,
                    is_default = :isDefault,
                    is_enabled = :isEnabled,
                    last_detected_at = COALESCE(:lastDetectedAt, last_detected_at),
                    updated_by = :username,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :id
                """;
        jdbcTemplate.update(sql, printerParams(request, username).addValue("id", id));
        return findPrinterById(id).orElseThrow();
    }

    @Override
    public void clearDefaultPrinters(String workstationId) {
        String sql = """
                UPDATE printer_devices
                SET is_default = FALSE, updated_at = CURRENT_TIMESTAMP
                WHERE is_default = TRUE
                  AND COALESCE(workstation_id, '') = COALESCE(CAST(:workstationId AS VARCHAR), '')
                """;
        jdbcTemplate.update(sql, new MapSqlParameterSource("workstationId", workstationId));
    }

    @Override
    public PrinterDeviceDto setDefaultPrinter(Long id, String username) {
        String sql = """
                UPDATE printer_devices
                SET is_default = TRUE, updated_by = :username, updated_at = CURRENT_TIMESTAMP
                WHERE id = :id
                """;
        jdbcTemplate.update(sql, new MapSqlParameterSource().addValue("id", id).addValue("username", username));
        return findPrinterById(id).orElseThrow();
    }

    @Override
    public PrinterDeviceDto updatePrinterStatus(Long id, boolean enabled, String username) {
        String sql = """
                UPDATE printer_devices
                SET is_enabled = :enabled, updated_by = :username, updated_at = CURRENT_TIMESTAMP
                WHERE id = :id
                """;
        jdbcTemplate.update(sql, new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("enabled", enabled)
                .addValue("username", username));
        return findPrinterById(id).orElseThrow();
    }

    @Override
    public void clearPrinterFromMappings(Long printerId) {
        jdbcTemplate.update(
                "UPDATE document_print_mappings SET printer_device_id = NULL, updated_at = CURRENT_TIMESTAMP WHERE printer_device_id = :printerId",
                new MapSqlParameterSource("printerId", printerId)
        );
    }

    @Override
    public void deletePrinter(Long id) {
        jdbcTemplate.update("DELETE FROM printer_devices WHERE id = :id", new MapSqlParameterSource("id", id));
    }

    @Override
    public List<PrintProfileDto> findAllProfiles() {
        return jdbcTemplate.query(
                "SELECT * FROM print_profiles ORDER BY is_system_default DESC, LOWER(profile_name) ASC",
                new MapSqlParameterSource(),
                profileMapper
        );
    }

    @Override
    public Optional<PrintProfileDto> findProfileById(Long id) {
        return jdbcTemplate.query(
                "SELECT * FROM print_profiles WHERE id = :id",
                new MapSqlParameterSource("id", id),
                profileMapper
        ).stream().findFirst();
    }

    @Override
    public boolean existsProfileName(String profileName, Long excludeId) {
        String sql = """
                SELECT COUNT(*) FROM print_profiles
                WHERE LOWER(profile_name) = LOWER(:profileName)
                  AND (CAST(:excludeId AS BIGINT) IS NULL OR id <> :excludeId)
                """;
        Integer count = jdbcTemplate.queryForObject(sql, new MapSqlParameterSource()
                .addValue("profileName", profileName)
                .addValue("excludeId", excludeId), Integer.class);
        return count != null && count > 0;
    }

    @Override
    public boolean isProfileReferencedByMappings(Long profileId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM document_print_mappings WHERE print_profile_id = :profileId",
                new MapSqlParameterSource("profileId", profileId),
                Integer.class
        );
        return count != null && count > 0;
    }

    @Override
    public PrintProfileDto createProfile(PrintProfileRequest request) {
        String sql = """
                INSERT INTO print_profiles (
                    profile_name, printer_category, paper_size, paper_width, paper_height,
                    orientation, margin_top, margin_bottom, margin_left, margin_right,
                    copies, scale, encoding, cut_after_print, drawer_kick,
                    barcode_format, label_width, label_height, label_gap, dpi,
                    header_text, footer_text, is_system_default
                ) VALUES (
                    :profileName, :printerCategory, :paperSize, :paperWidth, :paperHeight,
                    :orientation, :marginTop, :marginBottom, :marginLeft, :marginRight,
                    :copies, :scale, :encoding, :cutAfterPrint, :drawerKick,
                    :barcodeFormat, :labelWidth, :labelHeight, :labelGap, :dpi,
                    :headerText, :footerText, :isSystemDefault
                )
                RETURNING *
                """;
        return jdbcTemplate.queryForObject(sql, profileParams(request), profileMapper);
    }

    @Override
    public PrintProfileDto updateProfile(Long id, PrintProfileRequest request) {
        String sql = """
                UPDATE print_profiles
                SET profile_name = :profileName,
                    printer_category = :printerCategory,
                    paper_size = :paperSize,
                    paper_width = :paperWidth,
                    paper_height = :paperHeight,
                    orientation = :orientation,
                    margin_top = :marginTop,
                    margin_bottom = :marginBottom,
                    margin_left = :marginLeft,
                    margin_right = :marginRight,
                    copies = :copies,
                    scale = :scale,
                    encoding = :encoding,
                    cut_after_print = :cutAfterPrint,
                    drawer_kick = :drawerKick,
                    barcode_format = :barcodeFormat,
                    label_width = :labelWidth,
                    label_height = :labelHeight,
                    label_gap = :labelGap,
                    dpi = :dpi,
                    header_text = :headerText,
                    footer_text = :footerText,
                    is_system_default = :isSystemDefault,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :id
                RETURNING *
                """;
        return jdbcTemplate.queryForObject(sql, profileParams(request).addValue("id", id), profileMapper);
    }

    @Override
    public void deleteProfile(Long id) {
        jdbcTemplate.update("DELETE FROM print_profiles WHERE id = :id", new MapSqlParameterSource("id", id));
    }

    private static final String MAPPING_SELECT = """
            SELECT m.*,
                   d.printer_name,
                   d.system_printer_name,
                   COALESCE(d.is_enabled, FALSE) AS printer_enabled,
                   p.profile_name
            FROM document_print_mappings m
            LEFT JOIN printer_devices d ON d.id = m.printer_device_id
            JOIN print_profiles p ON p.id = m.print_profile_id
            """;

    @Override
    public List<DocumentPrintMappingDto> findAllMappings() {
        return jdbcTemplate.query(
                MAPPING_SELECT + " ORDER BY m.document_type ASC",
                new MapSqlParameterSource(),
                mappingMapper
        );
    }

    @Override
    public Optional<DocumentPrintMappingDto> findMappingByDocumentType(String documentType) {
        return jdbcTemplate.query(
                MAPPING_SELECT + " WHERE m.document_type = :documentType",
                new MapSqlParameterSource("documentType", documentType),
                mappingMapper
        ).stream().findFirst();
    }

    @Override
    public DocumentPrintMappingDto upsertMapping(DocumentPrintMappingRequest request) {
        String sql = """
                INSERT INTO document_print_mappings (
                    document_type, printer_device_id, print_profile_id, default_copies,
                    auto_print, require_preview, allow_manual_override, is_enabled
                ) VALUES (
                    :documentType, :printerDeviceId, :printProfileId, :defaultCopies,
                    :autoPrint, :requirePreview, :allowManualOverride, :isEnabled
                )
                ON CONFLICT (document_type) DO UPDATE SET
                    printer_device_id = EXCLUDED.printer_device_id,
                    print_profile_id = EXCLUDED.print_profile_id,
                    default_copies = EXCLUDED.default_copies,
                    auto_print = EXCLUDED.auto_print,
                    require_preview = EXCLUDED.require_preview,
                    allow_manual_override = EXCLUDED.allow_manual_override,
                    is_enabled = EXCLUDED.is_enabled,
                    updated_at = CURRENT_TIMESTAMP
                """;
        jdbcTemplate.update(sql, new MapSqlParameterSource()
                .addValue("documentType", request.documentType().trim().toUpperCase())
                .addValue("printerDeviceId", request.printerDeviceId())
                .addValue("printProfileId", request.printProfileId())
                .addValue("defaultCopies", request.defaultCopies())
                .addValue("autoPrint", Boolean.TRUE.equals(request.autoPrint()))
                .addValue("requirePreview", request.requirePreview() == null || request.requirePreview())
                .addValue("allowManualOverride", request.allowManualOverride() == null || request.allowManualOverride())
                .addValue("isEnabled", request.isEnabled() == null || request.isEnabled()));
        return findMappingByDocumentType(request.documentType().trim().toUpperCase()).orElseThrow();
    }

    @Override
    public List<PrintTemplateDto> findAllTemplates() {
        return jdbcTemplate.query(
                "SELECT * FROM print_templates ORDER BY document_type ASC, is_default DESC, LOWER(template_name) ASC",
                new MapSqlParameterSource(),
                templateMapper
        );
    }

    @Override
    public Optional<PrintTemplateDto> findTemplateById(Long id) {
        return jdbcTemplate.query(
                "SELECT * FROM print_templates WHERE id = :id",
                new MapSqlParameterSource("id", id),
                templateMapper
        ).stream().findFirst();
    }

    @Override
    public boolean existsTemplateName(String documentType, String templateName, Long excludeId) {
        String sql = """
                SELECT COUNT(*) FROM print_templates
                WHERE document_type = :documentType
                  AND LOWER(template_name) = LOWER(:templateName)
                  AND (CAST(:excludeId AS BIGINT) IS NULL OR id <> :excludeId)
                """;
        Integer count = jdbcTemplate.queryForObject(sql, new MapSqlParameterSource()
                .addValue("documentType", documentType)
                .addValue("templateName", templateName)
                .addValue("excludeId", excludeId), Integer.class);
        return count != null && count > 0;
    }

    @Override
    public PrintTemplateDto createTemplate(PrintTemplateRequest request) {
        String sql = """
                INSERT INTO print_templates (
                    template_name, document_type, layout_type, template_config, is_default, is_enabled
                ) VALUES (
                    :templateName, :documentType, :layoutType, CAST(:templateConfig AS jsonb), :isDefault, :isEnabled
                )
                RETURNING *
                """;
        return jdbcTemplate.queryForObject(sql, new MapSqlParameterSource()
                .addValue("templateName", request.templateName().trim())
                .addValue("documentType", request.documentType().trim().toUpperCase())
                .addValue("layoutType", request.layoutType().trim().toUpperCase())
                .addValue("templateConfig", writeJsonMap(request.templateConfig()))
                .addValue("isDefault", Boolean.TRUE.equals(request.isDefault()))
                .addValue("isEnabled", request.isEnabled() == null || request.isEnabled()), templateMapper);
    }

    @Override
    public PrintTemplateDto updateTemplate(Long id, PrintTemplateRequest request) {
        String sql = """
                UPDATE print_templates
                SET template_name = :templateName,
                    document_type = :documentType,
                    layout_type = :layoutType,
                    template_config = CAST(:templateConfig AS jsonb),
                    is_default = :isDefault,
                    is_enabled = :isEnabled,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :id
                RETURNING *
                """;
        return jdbcTemplate.queryForObject(sql, new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("templateName", request.templateName().trim())
                .addValue("documentType", request.documentType().trim().toUpperCase())
                .addValue("layoutType", request.layoutType().trim().toUpperCase())
                .addValue("templateConfig", writeJsonMap(request.templateConfig()))
                .addValue("isDefault", Boolean.TRUE.equals(request.isDefault()))
                .addValue("isEnabled", request.isEnabled() == null || request.isEnabled()), templateMapper);
    }

    @Override
    public void clearDefaultTemplatesForDocumentType(String documentType) {
        jdbcTemplate.update(
                "UPDATE print_templates SET is_default = FALSE, updated_at = CURRENT_TIMESTAMP WHERE document_type = :documentType AND is_default = TRUE",
                new MapSqlParameterSource("documentType", documentType)
        );
    }

    @Override
    public PrintTemplateDto setDefaultTemplate(Long id) {
        return jdbcTemplate.queryForObject(
                "UPDATE print_templates SET is_default = TRUE, updated_at = CURRENT_TIMESTAMP WHERE id = :id RETURNING *",
                new MapSqlParameterSource("id", id),
                templateMapper
        );
    }

    @Override
    public PageResponse<PrintJobDto> findPrintJobs(int page, int size, String documentType, String status) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("documentType", documentType)
                .addValue("status", status)
                .addValue("limit", size)
                .addValue("offset", (long) page * size);

        String where = """
                WHERE (CAST(:documentType AS VARCHAR) IS NULL OR document_type = :documentType)
                  AND (CAST(:status AS VARCHAR) IS NULL OR status = :status)
                """;

        Long total = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM print_jobs " + where, params, Long.class);
        long totalElements = total == null ? 0L : total;

        List<PrintJobDto> content = jdbcTemplate.query(
                "SELECT * FROM print_jobs " + where + " ORDER BY requested_at DESC, id DESC LIMIT :limit OFFSET :offset",
                params,
                jobMapper
        );
        int totalPages = size == 0 ? 0 : (int) Math.ceil((double) totalElements / size);
        return new PageResponse<>(
                content,
                page,
                size,
                totalElements,
                totalPages,
                page == 0,
                page + 1 >= totalPages
        );
    }

    @Override
    public Optional<PrintJobDto> findPrintJobById(Long id) {
        return jdbcTemplate.query(
                "SELECT * FROM print_jobs WHERE id = :id",
                new MapSqlParameterSource("id", id),
                jobMapper
        ).stream().findFirst();
    }

    @Override
    public PrintJobDto createPrintJob(PrintJobCreateRequest request, String requestedBy) {
        boolean terminal = isTerminalStatus(request.status());
        String sql = """
                INSERT INTO print_jobs (
                    document_type, document_id, document_number,
                    printer_device_id, printer_name_snapshot,
                    print_profile_id, profile_name_snapshot,
                    copies, execution_environment, status, error_message,
                    requested_by, completed_at
                ) VALUES (
                    :documentType, :documentId, :documentNumber,
                    :printerDeviceId, :printerNameSnapshot,
                    :printProfileId, :profileNameSnapshot,
                    :copies, :executionEnvironment, :status, :errorMessage,
                    :requestedBy, :completedAt
                )
                RETURNING *
                """;
        return jdbcTemplate.queryForObject(sql, new MapSqlParameterSource()
                .addValue("documentType", request.documentType().trim().toUpperCase())
                .addValue("documentId", request.documentId())
                .addValue("documentNumber", request.documentNumber())
                .addValue("printerDeviceId", request.printerDeviceId())
                .addValue("printerNameSnapshot", request.printerNameSnapshot())
                .addValue("printProfileId", request.printProfileId())
                .addValue("profileNameSnapshot", request.profileNameSnapshot())
                .addValue("copies", request.copies())
                .addValue("executionEnvironment", request.executionEnvironment().trim().toUpperCase())
                .addValue("status", request.status().trim().toUpperCase())
                .addValue("errorMessage", request.errorMessage())
                .addValue("requestedBy", requestedBy)
                .addValue("completedAt", terminal ? Timestamp.from(Instant.now()) : null), jobMapper);
    }

    @Override
    public PrintJobDto updatePrintJobStatus(Long id, String status, String errorMessage) {
        boolean terminal = isTerminalStatus(status);
        String sql = """
                UPDATE print_jobs
                SET status = :status,
                    error_message = :errorMessage,
                    completed_at = CASE WHEN :terminal THEN CURRENT_TIMESTAMP ELSE completed_at END
                WHERE id = :id
                RETURNING *
                """;
        return jdbcTemplate.queryForObject(sql, new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("status", status.trim().toUpperCase())
                .addValue("errorMessage", errorMessage)
                .addValue("terminal", terminal), jobMapper);
    }

    private MapSqlParameterSource printerParams(PrinterDeviceRequest request, String username) {
        return new MapSqlParameterSource()
                .addValue("printerName", request.printerName().trim())
                .addValue("systemPrinterName", request.systemPrinterName().trim())
                .addValue("printerCategory", request.printerCategory().trim().toUpperCase())
                .addValue("connectionType", request.connectionType().trim().toUpperCase())
                .addValue("connectionConfig", writeJsonMap(request.connectionConfig()))
                .addValue("protocol", request.protocol().trim().toUpperCase())
                .addValue("workstationId", blankToNull(request.workstationId()))
                .addValue("isDefault", Boolean.TRUE.equals(request.isDefault()))
                .addValue("isEnabled", request.isEnabled() == null || request.isEnabled())
                .addValue("lastDetectedAt", request.lastDetectedAt() == null ? null : Timestamp.from(request.lastDetectedAt()))
                .addValue("username", username);
    }

    private MapSqlParameterSource profileParams(PrintProfileRequest request) {
        return new MapSqlParameterSource()
                .addValue("profileName", request.profileName().trim())
                .addValue("printerCategory", request.printerCategory().trim().toUpperCase())
                .addValue("paperSize", request.paperSize().trim().toUpperCase())
                .addValue("paperWidth", request.paperWidth())
                .addValue("paperHeight", request.paperHeight())
                .addValue("orientation", request.orientation().trim().toUpperCase())
                .addValue("marginTop", request.marginTop())
                .addValue("marginBottom", request.marginBottom())
                .addValue("marginLeft", request.marginLeft())
                .addValue("marginRight", request.marginRight())
                .addValue("copies", request.copies())
                .addValue("scale", request.scale())
                .addValue("encoding", request.encoding().trim())
                .addValue("cutAfterPrint", Boolean.TRUE.equals(request.cutAfterPrint()))
                .addValue("drawerKick", Boolean.TRUE.equals(request.drawerKick()))
                .addValue("barcodeFormat", blankToNull(request.barcodeFormat()))
                .addValue("labelWidth", request.labelWidth())
                .addValue("labelHeight", request.labelHeight())
                .addValue("labelGap", request.labelGap())
                .addValue("dpi", request.dpi())
                .addValue("headerText", blankToNull(request.headerText()))
                .addValue("footerText", blankToNull(request.footerText()))
                .addValue("isSystemDefault", Boolean.TRUE.equals(request.isSystemDefault()));
    }

    private Map<String, Object> readJsonMap(String json) {
        if (json == null || json.isBlank()) {
            return Collections.emptyMap();
        }
        try {
            return objectMapper.readValue(json, MAP_TYPE);
        } catch (JacksonException ex) {
            return Collections.emptyMap();
        }
    }

    private String writeJsonMap(Map<String, Object> map) {
        if (map == null || map.isEmpty()) {
            return "{}";
        }
        try {
            return objectMapper.writeValueAsString(map);
        } catch (JacksonException ex) {
            return "{}";
        }
    }

    private static boolean isTerminalStatus(String status) {
        if (status == null) return false;
        String upper = status.trim().toUpperCase();
        return "COMPLETED".equals(upper) || "FAILED".equals(upper) || "CANCELLED".equals(upper)
                || "SUBMITTED_TO_OS".equals(upper) || "DIALOG_OPENED".equals(upper);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static Instant toInstant(Timestamp ts) {
        return ts == null ? null : ts.toInstant();
    }
}
