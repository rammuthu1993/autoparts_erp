package com.autoparts.erp.ai.rag;

import com.autoparts.erp.ai.model.ChunkInsert;
import com.autoparts.erp.ai.model.EmbeddedChunkRow;
import com.autoparts.erp.ai.model.KnowledgeChunkRecord;
import com.autoparts.erp.ai.model.KnowledgeDocumentRecord;
import com.autoparts.erp.ai.model.ScoredChunk;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Array;
import java.sql.Connection;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
/**
 * Persists and retrieves authorized, approved knowledge documents and chunks in
 * PostgreSQL using full-text search and optional vector similarity scoring.
 */
@Repository
public class VectorRepository {

	private final NamedParameterJdbcTemplate jdbc;

	public VectorRepository(@Qualifier("namedParameterJdbcTemplate") NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public int nextVersionForCode(String documentCode) {
		Integer maxVersion = jdbc.queryForObject(
				"SELECT COALESCE(MAX(version), 0) FROM knowledge_documents WHERE document_code = :code",
				new MapSqlParameterSource("code", documentCode), Integer.class);
		return (maxVersion == null ? 0 : maxVersion) + 1;
	}

	public void deactivateActiveVersions(String documentCode) {
		jdbc.update("""
				UPDATE knowledge_chunks
				SET active = FALSE
				WHERE document_id IN (
				    SELECT id FROM knowledge_documents WHERE document_code = :code AND active = TRUE
				)
				""", new MapSqlParameterSource("code", documentCode));
		jdbc.update("""
				UPDATE knowledge_documents
				SET active = FALSE, updated_at = CURRENT_TIMESTAMP
				WHERE document_code = :code AND active = TRUE
				""", new MapSqlParameterSource("code", documentCode));
	}

	public KnowledgeDocumentRecord insertDocument(UUID id, String documentCode, String title, String documentType,
			String contentFormat, int version, String requiredRole, String approvalStatus, String approvedBy,
			Instant approvedAt, Instant effectiveFrom, Instant effectiveUntil, String ingestionStatus, String fileName,
			String fileHashSha256, long fileSizeBytes, String createdBy) {
		jdbc.update("""
				INSERT INTO knowledge_documents (
				    id, document_code, title, document_type, content_format, version,
				    required_role, active, approval_status, approved_by, approved_at,
				    effective_from, effective_until, ingestion_status,
				    file_name, file_hash_sha256, file_size_bytes, created_by
				) VALUES (
				    :id, :documentCode, :title, :documentType, :contentFormat, :version,
				    :requiredRole, TRUE, :approvalStatus, :approvedBy, :approvedAt,
				    :effectiveFrom, :effectiveUntil, :ingestionStatus,
				    :fileName, :fileHashSha256, :fileSizeBytes, :createdBy
				)
				""", new MapSqlParameterSource().addValue("id", id).addValue("documentCode", documentCode)
				.addValue("title", title).addValue("documentType", documentType)
				.addValue("contentFormat", contentFormat).addValue("version", version)
				.addValue("requiredRole", requiredRole).addValue("approvalStatus", approvalStatus)
				.addValue("approvedBy", approvedBy).addValue("approvedAt", toTimestamp(approvedAt))
				.addValue("effectiveFrom", toTimestamp(effectiveFrom))
				.addValue("effectiveUntil", toTimestamp(effectiveUntil)).addValue("ingestionStatus", ingestionStatus)
				.addValue("fileName", fileName).addValue("fileHashSha256", fileHashSha256)
				.addValue("fileSizeBytes", fileSizeBytes).addValue("createdBy", createdBy));
		return findDocumentById(id).orElseThrow();
	}

	public void updateIngestionStatus(UUID documentId, String ingestionStatus, String ingestionError,
			String embeddingModel, Integer embeddingDimensions) {
		jdbc.update("""
				UPDATE knowledge_documents
				SET ingestion_status = :status,
				    ingestion_error = :error,
				    embedding_model = COALESCE(:embeddingModel, embedding_model),
				    embedding_dimensions = COALESCE(:embeddingDimensions, embedding_dimensions),
				    updated_at = CURRENT_TIMESTAMP
				WHERE id = :id
				""",
				new MapSqlParameterSource().addValue("id", documentId).addValue("status", ingestionStatus)
						.addValue("error", ingestionError).addValue("embeddingModel", embeddingModel)
						.addValue("embeddingDimensions", embeddingDimensions));
	}

	public void insertChunks(UUID documentId, List<ChunkInsert> chunks) {
		if (chunks == null || chunks.isEmpty()) {
			return;
		}
		String sql = """
				INSERT INTO knowledge_chunks (
				    document_id, chunk_index, section_title, chunk_text, token_count,
				    chunk_hash_sha256, page_number, embedding, embedding_model, embedding_dimensions, active
				) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, TRUE)
				""";
		jdbc.getJdbcTemplate().batchUpdate(sql, chunks, chunks.size(), (ps, chunk) -> {
			ps.setObject(1, documentId);
			ps.setInt(2, chunk.chunkIndex());
			ps.setString(3, chunk.sectionTitle());
			ps.setString(4, chunk.chunkText());
			ps.setInt(5, chunk.tokenCount());
			ps.setString(6, chunk.chunkHashSha256());
			if (chunk.pageNumber() != null) {
				ps.setInt(7, chunk.pageNumber());
			} else {
				ps.setNull(7, Types.INTEGER);
			}
			if (chunk.embedding() != null && chunk.embedding().length > 0) {
				Connection conn = ps.getConnection();
				Double[] boxed = new Double[chunk.embedding().length];
				for (int i = 0; i < chunk.embedding().length; i++) {
					boxed[i] = (double) chunk.embedding()[i];
				}
				Array sqlArray = conn.createArrayOf("float8", boxed);
				ps.setArray(8, sqlArray);
			} else {
				ps.setNull(8, Types.ARRAY);
			}
			ps.setString(9, chunk.embeddingModel());
			if (chunk.embeddingDimensions() != null) {
				ps.setInt(10, chunk.embeddingDimensions());
			} else {
				ps.setNull(10, Types.INTEGER);
			}
		});
	}

	public Optional<KnowledgeDocumentRecord> findDocumentById(UUID id) {
		List<KnowledgeDocumentRecord> rows = jdbc.query(
				"""
						SELECT d.id, d.document_code, d.title, d.document_type, d.content_format,
						       d.version, d.required_role, d.active, d.approval_status,
						       d.approved_by, d.approved_at, d.rejected_by, d.rejected_at,
						       d.effective_from, d.effective_until, d.ingestion_status, d.ingestion_error,
						       d.embedding_model, d.embedding_dimensions, d.file_name, d.file_hash_sha256,
						       d.file_size_bytes, d.created_by, d.created_at, d.updated_at,
						       (SELECT COUNT(*) FROM knowledge_chunks c WHERE c.document_id = d.id AND c.active = TRUE) AS chunk_count
						FROM knowledge_documents d
						WHERE d.id = :id
						""",
				new MapSqlParameterSource("id", id), (rs, rowNum) -> mapDocument(rs));
		return rows.stream().findFirst();
	}

	public List<KnowledgeDocumentRecord> listDocuments(String documentType, String approvalStatus, Boolean activeOnly,
			int page, int size) {
		int safePage = Math.max(0, page);
		int safeSize = Math.max(1, Math.min(size, 100));
		MapSqlParameterSource params = new MapSqlParameterSource()
				.addValue("limit", safeSize)
				.addValue("offset", safePage * safeSize);
		String whereClause = buildDocumentWhereClause(documentType, approvalStatus, activeOnly, params);

		return jdbc.query(
				"""
						SELECT d.id, d.document_code, d.title, d.document_type, d.content_format,
						       d.version, d.required_role, d.active, d.approval_status,
						       d.approved_by, d.approved_at, d.rejected_by, d.rejected_at,
						       d.effective_from, d.effective_until, d.ingestion_status, d.ingestion_error,
						       d.embedding_model, d.embedding_dimensions, d.file_name, d.file_hash_sha256,
						       d.file_size_bytes, d.created_by, d.created_at, d.updated_at,
						       (SELECT COUNT(*) FROM knowledge_chunks c WHERE c.document_id = d.id AND c.active = TRUE) AS chunk_count
						FROM knowledge_documents d
						""" + whereClause + """
						ORDER BY d.updated_at DESC, d.created_at DESC
						LIMIT :limit OFFSET :offset
						""",
				params, (rs, rowNum) -> mapDocument(rs));
	}

	public long countDocuments(String documentType, String approvalStatus, Boolean activeOnly) {
		MapSqlParameterSource params = new MapSqlParameterSource();
		String whereClause = buildDocumentWhereClause(documentType, approvalStatus, activeOnly, params);
		Long count = jdbc.queryForObject(
				"SELECT COUNT(*) FROM knowledge_documents d\n" + whereClause,
				params,
				Long.class);
		return count == null ? 0L : count;
	}

	private static String buildDocumentWhereClause(
			String documentType,
			String approvalStatus,
			Boolean activeOnly,
			MapSqlParameterSource params
	) {
		List<String> conditions = new ArrayList<>();
		String normalizedType = blankToNull(documentType);
		if (normalizedType != null) {
			conditions.add("d.document_type = :documentType");
			params.addValue("documentType", normalizedType);
		}
		String normalizedStatus = blankToNull(approvalStatus);
		if (normalizedStatus != null) {
			conditions.add("d.approval_status = :approvalStatus");
			params.addValue("approvalStatus", normalizedStatus);
		}
		if (activeOnly != null) {
			conditions.add("d.active = :activeOnly");
			params.addValue("activeOnly", activeOnly);
		}
		return conditions.isEmpty() ? "" : "WHERE " + String.join(" AND ", conditions) + "\n";
	}

	public int approveDocument(UUID id, String approvedBy) {
		return jdbc.update("""
				UPDATE knowledge_documents
				SET approval_status = 'APPROVED',
				    approved_by = :approvedBy,
				    approved_at = CURRENT_TIMESTAMP,
				    rejected_by = NULL,
				    rejected_at = NULL,
				    updated_at = CURRENT_TIMESTAMP
				WHERE id = :id
				""", new MapSqlParameterSource().addValue("id", id).addValue("approvedBy", approvedBy));
	}

	public int rejectDocument(UUID id, String rejectedBy) {
		return jdbc.update("""
				UPDATE knowledge_documents
				SET approval_status = 'REJECTED',
				    rejected_by = :rejectedBy,
				    rejected_at = CURRENT_TIMESTAMP,
				    updated_at = CURRENT_TIMESTAMP
				WHERE id = :id
				""", new MapSqlParameterSource().addValue("id", id).addValue("rejectedBy", rejectedBy));
	}

	public int deactivateDocument(UUID id) {
		jdbc.update("UPDATE knowledge_chunks SET active = FALSE WHERE document_id = :id",
				new MapSqlParameterSource("id", id));
		return jdbc.update("""
				UPDATE knowledge_documents
				SET active = FALSE, updated_at = CURRENT_TIMESTAMP
				WHERE id = :id
				""", new MapSqlParameterSource("id", id));
	}

	public List<KnowledgeChunkRecord> search(String query, Set<String> roles, int limit) {
		if (query == null || query.isBlank()) {
			return List.of();
		}
		int safeLimit = Math.max(1, Math.min(limit, 20));
		List<String> roleList = normalizeRoles(roles);

		return jdbc.query("""
				SELECT c.id,
				       c.document_id,
				       d.document_code,
				       d.title,
				       d.version,
				       c.section_title,
				       c.chunk_text,
				       c.page_number,
				       ts_rank_cd(c.chunk_vector, websearch_to_tsquery('english', :query)) AS rank
				FROM knowledge_chunks c
				JOIN knowledge_documents d ON d.id = c.document_id
				WHERE c.active = TRUE
				  AND d.active = TRUE
				  AND d.approval_status = 'APPROVED'
				  AND (d.effective_from IS NULL OR d.effective_from <= CURRENT_TIMESTAMP)
				  AND (d.effective_until IS NULL OR d.effective_until > CURRENT_TIMESTAMP)
				  AND (d.required_role = 'PUBLIC' OR d.required_role IN (:roles))
				  AND c.chunk_vector @@ websearch_to_tsquery('english', :query)
				ORDER BY rank DESC, d.updated_at DESC, c.chunk_index ASC, c.id ASC
				LIMIT :limit
				""", new MapSqlParameterSource().addValue("query", query.strip()).addValue("roles", roleList)
				.addValue("limit", safeLimit), (rs, rowNum) -> mapChunk(rs));
	}

	public List<KnowledgeChunkRecord> searchHybrid(String query, float[] queryEmbedding, Set<String> roles, int limit,
			double semanticWeight, double keywordWeight, double minSimilarity) {
		if (query == null || query.isBlank()) {
			return List.of();
		}
		int safeLimit = Math.max(1, Math.min(limit, 20));
		List<KnowledgeChunkRecord> keywordMatches = search(query, roles, Math.max(safeLimit * 2, 12));
		if (queryEmbedding == null || queryEmbedding.length == 0) {
			return keywordMatches.stream().limit(safeLimit).toList();
		}

		List<String> roleList = normalizeRoles(roles);
		List<EmbeddedChunkRow> semanticCandidates = jdbc.query("""
				SELECT c.id,
				       c.document_id,
				       d.document_code,
				       d.title,
				       d.version,
				       c.section_title,
				       c.chunk_text,
				       c.page_number,
				       c.embedding
				FROM knowledge_chunks c
				JOIN knowledge_documents d ON d.id = c.document_id
				WHERE c.active = TRUE
				  AND d.active = TRUE
				  AND d.approval_status = 'APPROVED'
				  AND (d.effective_from IS NULL OR d.effective_from <= CURRENT_TIMESTAMP)
				  AND (d.effective_until IS NULL OR d.effective_until > CURRENT_TIMESTAMP)
				  AND (d.required_role = 'PUBLIC' OR d.required_role IN (:roles))
				  AND c.embedding IS NOT NULL
				ORDER BY d.updated_at DESC, c.chunk_index ASC
				LIMIT 200
				""", new MapSqlParameterSource("roles", roleList), (rs, rowNum) -> {
			Array embArr = rs.getArray("embedding");
			double[] vec = null;
			if (embArr != null) {
				Object raw = embArr.getArray();
				if (raw instanceof Double[] doubles) {
					vec = new double[doubles.length];
					for (int i = 0; i < doubles.length; i++) {
						vec[i] = doubles[i] != null ? doubles[i] : 0.0;
					}
				}
			}
			return new EmbeddedChunkRow(mapChunk(rs), vec);
		});

		Map<Long, Double> keywordScores = new HashMap<>();
		for (int i = 0; i < keywordMatches.size(); i++) {
			double rankScore = 1.0 - (i / (double) Math.max(1, keywordMatches.size()));
			keywordScores.put(keywordMatches.get(i).chunkId(), rankScore);
		}

		Map<Long, ScoredChunk> combined = new HashMap<>();
		for (KnowledgeChunkRecord kw : keywordMatches) {
			double kwScore = keywordScores.getOrDefault(kw.chunkId(), 0.0);
			combined.put(kw.chunkId(), new ScoredChunk(kw, keywordWeight * kwScore));
		}

		for (EmbeddedChunkRow candidate : semanticCandidates) {
			double sim = cosineSimilarity(queryEmbedding, candidate.embedding());
			if (sim < minSimilarity && !keywordScores.containsKey(candidate.chunk().chunkId())) {
				continue;
			}
			double kwScore = keywordScores.getOrDefault(candidate.chunk().chunkId(), 0.0);
			double total = (semanticWeight * Math.max(0.0, sim)) + (keywordWeight * kwScore);
			combined.put(candidate.chunk().chunkId(), new ScoredChunk(candidate.chunk(), total));
		}

		return combined.values().stream().sorted(Comparator.comparingDouble(ScoredChunk::score).reversed())
				.limit(safeLimit).map(ScoredChunk::chunk).toList();
	}

	private static List<String> normalizeRoles(Set<String> roles) {
		if (roles == null || roles.isEmpty()) {
			return List.of("PUBLIC");
		}
		List<String> list = new ArrayList<>();
		list.add("PUBLIC");
		for (String role : roles) {
			if (role != null && !role.isBlank()) {
				String trimmed = role.strip();
				list.add(trimmed);
				if (!trimmed.startsWith("ROLE_")) {
					list.add("ROLE_" + trimmed);
				}
			}
		}
		return list;
	}

	private static double cosineSimilarity(float[] a, double[] b) {
		if (a == null || b == null || a.length == 0 || a.length != b.length) {
			return 0.0;
		}
		double dot = 0.0;
		double normA = 0.0;
		double normB = 0.0;
		for (int i = 0; i < a.length; i++) {
			dot += a[i] * b[i];
			normA += a[i] * a[i];
			normB += b[i] * b[i];
		}
		double denom = Math.sqrt(normA) * Math.sqrt(normB);
		return denom == 0.0 ? 0.0 : dot / denom;
	}

	private static KnowledgeChunkRecord mapChunk(ResultSet rs) throws SQLException {
		int page = rs.getInt("page_number");
		Integer pageNumber = rs.wasNull() ? null : page;
		return new KnowledgeChunkRecord(rs.getLong("id"), rs.getObject("document_id", UUID.class),
				rs.getString("document_code"), rs.getString("title"), rs.getInt("version"),
				rs.getString("section_title"), rs.getString("chunk_text"), pageNumber);
	}

	private static KnowledgeDocumentRecord mapDocument(ResultSet rs) throws SQLException {
		Integer embDim = rs.getObject("embedding_dimensions", Integer.class);
		return new KnowledgeDocumentRecord(rs.getObject("id", UUID.class), rs.getString("document_code"),
				rs.getString("title"), rs.getString("document_type"), rs.getString("content_format"),
				rs.getInt("version"), rs.getString("required_role"), rs.getBoolean("active"),
				rs.getString("approval_status"), rs.getString("approved_by"), toInstant(rs.getTimestamp("approved_at")),
				rs.getString("rejected_by"), toInstant(rs.getTimestamp("rejected_at")),
				toInstant(rs.getTimestamp("effective_from")), toInstant(rs.getTimestamp("effective_until")),
				rs.getString("ingestion_status"), rs.getString("ingestion_error"), rs.getString("embedding_model"),
				embDim, rs.getString("file_name"), rs.getString("file_hash_sha256"), rs.getLong("file_size_bytes"),
				rs.getString("created_by"), toInstant(rs.getTimestamp("created_at")),
				toInstant(rs.getTimestamp("updated_at")), rs.getLong("chunk_count"));
	}

	private static Timestamp toTimestamp(Instant instant) {
		return instant == null ? null : Timestamp.from(instant);
	}

	private static Instant toInstant(Timestamp ts) {
		return ts == null ? null : ts.toInstant();
	}

	private static String blankToNull(String value) {
		return (value == null || value.isBlank()) ? null : value.strip();
	}
}
