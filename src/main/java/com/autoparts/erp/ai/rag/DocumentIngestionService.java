package com.autoparts.erp.ai.rag;

import com.autoparts.erp.ai.dto.DocumentUploadRequest;
import com.autoparts.erp.ai.model.ChunkDraft;
import com.autoparts.erp.ai.model.ChunkInsert;
import com.autoparts.erp.ai.model.ExtractedSegment;
import com.autoparts.erp.ai.model.KnowledgeDocumentRecord;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Extracts text from uploaded PDF/plain/Markdown/CSV/HTML/JSON documents,
 * chunks it with section/page metadata, generates embeddings when available,
 * and persists versioned knowledge documents and chunks for RAG retrieval.
 */
@Service
public class DocumentIngestionService {

    private static final Logger log = LoggerFactory.getLogger(DocumentIngestionService.class);
    private static final int DEFAULT_CHUNK_CHARS = 1800;
    private static final int DEFAULT_CHUNK_OVERLAP = 180;
    private static final Set<String> ALLOWED_DOCUMENT_TYPES = Set.of(
            "POLICY", "MANUAL", "SOP", "GUIDELINE", "HANDBOOK", "SPECIFICATION", "FAQ"
    );
    private static final Set<String> ALLOWED_REQUIRED_ROLES = Set.of(
            "PUBLIC", "ROLE_ADMIN", "ROLE_MANAGER", "ROLE_CASHIER"
    );

    private final VectorRepository vectorRepository;
    private final EmbeddingService embeddingService;
    private final ExecutorService ingestionExecutor;

    @Value("${app.ai.rag.max-file-bytes:10485760}")
    private long maxFileBytes = 10_485_760L;

    @Value("${app.ai.rag.max-extracted-chars:2000000}")
    private int maxExtractedChars = 2_000_000;

    @Value("${app.ai.rag.chunk-max-chars:1800}")
    private int chunkMaxChars = DEFAULT_CHUNK_CHARS;

    @Value("${app.ai.rag.chunk-overlap-chars:180}")
    private int chunkOverlapChars = DEFAULT_CHUNK_OVERLAP;

    @Value("${app.ai.rag.embedding-batch-size:16}")
    private int embeddingBatchSize = 16;

    @Value("${app.ai.rag.embedding-model:text-embedding-3-small}")
    private String embeddingModelName = "text-embedding-3-small";

    public DocumentIngestionService() {
        this.vectorRepository = null;
        this.embeddingService = null;
        this.ingestionExecutor = null;
    }

    public DocumentIngestionService(VectorRepository vectorRepository, EmbeddingService embeddingService) {
        this(vectorRepository, embeddingService, Executors.newVirtualThreadPerTaskExecutor());
    }

    @Autowired
    public DocumentIngestionService(
            VectorRepository vectorRepository,
            EmbeddingService embeddingService,
            @Qualifier("aiExecutionExecutor") ExecutorService ingestionExecutor
    ) {
        this.vectorRepository = vectorRepository;
        this.embeddingService = embeddingService;
        this.ingestionExecutor = ingestionExecutor != null ? ingestionExecutor : Executors.newVirtualThreadPerTaskExecutor();
    }

    @Transactional
    public KnowledgeDocumentRecord ingestDocument(
            MultipartFile file,
            DocumentUploadRequest request,
            String uploadedBy,
            boolean canAutoApprove
    ) throws IOException {
        if (vectorRepository == null) {
            throw new IllegalStateException("VectorRepository is required for document ingestion");
        }
        validateFile(file);

        byte[] bytes = file.getBytes();
        String originalFilename = sanitizeFilename(file.getOriginalFilename());
        String contentFormat = detectContentFormat(originalFilename);
        String documentType = normalizeDocumentType(request != null ? request.documentType() : null);
        String requiredRole = normalizeRequiredRole(request != null ? request.requiredRole() : null);
        String title = (request != null && request.title() != null && !request.title().isBlank())
                ? request.title().strip()
                : stripExtension(originalFilename);
        String documentCode = (request != null && request.documentCode() != null && !request.documentCode().isBlank())
                ? normalizeDocumentCode(request.documentCode())
                : normalizeDocumentCode(stripExtension(originalFilename));

        boolean autoApprove = canAutoApprove && request != null && Boolean.TRUE.equals(request.autoApprove());
        String approvalStatus = autoApprove ? "APPROVED" : "PENDING_APPROVAL";
        String approvedBy = autoApprove ? uploadedBy : null;
        Instant approvedAt = autoApprove ? Instant.now() : null;

        vectorRepository.deactivateActiveVersions(documentCode);
        int version = vectorRepository.nextVersionForCode(documentCode);
        UUID documentId = UUID.randomUUID();
        String fileHash = sha256Hex(bytes);

        vectorRepository.insertDocument(
                documentId,
                documentCode,
                title,
                documentType,
                contentFormat,
                version,
                requiredRole,
                approvalStatus,
                approvedBy,
                approvedAt,
                request != null ? request.effectiveFrom() : null,
                request != null ? request.effectiveUntil() : null,
                "EXTRACTING",
                originalFilename,
                fileHash,
                bytes.length,
                uploadedBy
        );

        try {
            List<ExtractedSegment> segments = extractSegments(bytes, contentFormat, title);
            if (segments.isEmpty()) {
                vectorRepository.updateIngestionStatus(documentId, "EXTRACTION_FAILED", "No extractable text found in document", null, null);
                throw new IllegalArgumentException("No extractable text found in uploaded document");
            }

            vectorRepository.updateIngestionStatus(documentId, "CHUNKING", null, null, null);
            List<ChunkDraft> chunkDrafts = chunkSegments(segments);
            if (chunkDrafts.isEmpty()) {
                vectorRepository.updateIngestionStatus(documentId, "EXTRACTION_FAILED", "Document produced zero text chunks", null, null);
                throw new IllegalArgumentException("Document produced zero text chunks");
            }

            vectorRepository.updateIngestionStatus(documentId, "EMBEDDING", null, null, null);
            List<float[]> embeddings = generateEmbeddings(chunkDrafts);
            Integer dimensions = embeddings.stream().filter(e -> e != null && e.length > 0).findFirst().map(e -> e.length).orElse(null);
            String usedModel = dimensions != null ? embeddingModelName : null;

            vectorRepository.updateIngestionStatus(documentId, "INDEXING", null, usedModel, dimensions);
            List<ChunkInsert> inserts = new ArrayList<>(chunkDrafts.size());
            for (int i = 0; i < chunkDrafts.size(); i++) {
                ChunkDraft draft = chunkDrafts.get(i);
                float[] vector = i < embeddings.size() ? embeddings.get(i) : null;
                inserts.add(new ChunkInsert(
                        i,
                        draft.sectionTitle(),
                        draft.text(),
                        estimateTokens(draft.text()),
                        sha256Hex(draft.text().getBytes(StandardCharsets.UTF_8)),
                        draft.pageNumber(),
                        vector,
                        vector != null ? usedModel : null,
                        vector != null ? vector.length : null
                ));
            }
            vectorRepository.insertChunks(documentId, inserts);
            vectorRepository.updateIngestionStatus(documentId, "COMPLETED", null, usedModel, dimensions);

            return vectorRepository.findDocumentById(documentId).orElseThrow();
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("Failed to ingest knowledge document {}: {}", documentId, ex.getMessage(), ex);
            vectorRepository.updateIngestionStatus(documentId, "INDEXING_FAILED", ex.getMessage(), null, null);
            throw new IllegalStateException("Failed to ingest document: " + ex.getMessage(), ex);
        }
    }

    public KnowledgeDocumentRecord ingestDocumentAsync(
            MultipartFile file,
            DocumentUploadRequest request,
            String uploadedBy,
            boolean canAutoApprove
    ) throws IOException {
        if (vectorRepository == null) {
            throw new IllegalStateException("VectorRepository is required for document ingestion");
        }
        validateFile(file);

        byte[] bytes = file.getBytes();
        String originalFilename = sanitizeFilename(file.getOriginalFilename());
        String contentFormat = detectContentFormat(originalFilename);
        String documentType = normalizeDocumentType(request != null ? request.documentType() : null);
        String requiredRole = normalizeRequiredRole(request != null ? request.requiredRole() : null);
        String title = (request != null && request.title() != null && !request.title().isBlank())
                ? request.title().strip()
                : stripExtension(originalFilename);
        String documentCode = (request != null && request.documentCode() != null && !request.documentCode().isBlank())
                ? normalizeDocumentCode(request.documentCode())
                : normalizeDocumentCode(stripExtension(originalFilename));

        boolean autoApprove = canAutoApprove && request != null && Boolean.TRUE.equals(request.autoApprove());
        String approvalStatus = autoApprove ? "APPROVED" : "PENDING_APPROVAL";
        String approvedBy = autoApprove ? uploadedBy : null;
        Instant approvedAt = autoApprove ? Instant.now() : null;

        vectorRepository.deactivateActiveVersions(documentCode);
        int version = vectorRepository.nextVersionForCode(documentCode);
        UUID documentId = UUID.randomUUID();
        String fileHash = sha256Hex(bytes);

        KnowledgeDocumentRecord initial = vectorRepository.insertDocument(
                documentId, documentCode, title, documentType, contentFormat, version,
                requiredRole, approvalStatus, approvedBy, approvedAt,
                request != null ? request.effectiveFrom() : null,
                request != null ? request.effectiveUntil() : null,
                "EXTRACTING", originalFilename, fileHash, bytes.length, uploadedBy
        );

        ExecutorService executor = this.ingestionExecutor != null ? this.ingestionExecutor : Executors.newVirtualThreadPerTaskExecutor();
        executor.submit(() -> {
            try {
                List<ExtractedSegment> segments = extractSegments(bytes, contentFormat, title);
                if (segments.isEmpty()) {
                    vectorRepository.updateIngestionStatus(documentId, "EXTRACTION_FAILED", "No extractable text found in document", null, null);
                    return;
                }
                vectorRepository.updateIngestionStatus(documentId, "CHUNKING", null, null, null);
                List<ChunkDraft> chunkDrafts = chunkSegments(segments);
                if (chunkDrafts.isEmpty()) {
                    vectorRepository.updateIngestionStatus(documentId, "EXTRACTION_FAILED", "Document produced zero text chunks", null, null);
                    return;
                }
                vectorRepository.updateIngestionStatus(documentId, "EMBEDDING", null, null, null);
                List<float[]> embeddings = generateEmbeddings(chunkDrafts);
                Integer dimensions = embeddings.stream().filter(e -> e != null && e.length > 0).findFirst().map(e -> e.length).orElse(null);
                String usedModel = dimensions != null ? embeddingModelName : null;

                vectorRepository.updateIngestionStatus(documentId, "INDEXING", null, usedModel, dimensions);
                List<ChunkInsert> inserts = new ArrayList<>(chunkDrafts.size());
                for (int i = 0; i < chunkDrafts.size(); i++) {
                    ChunkDraft draft = chunkDrafts.get(i);
                    float[] vector = i < embeddings.size() ? embeddings.get(i) : null;
                    inserts.add(new ChunkInsert(
                            i, draft.sectionTitle(), draft.text(), estimateTokens(draft.text()),
                            sha256Hex(draft.text().getBytes(StandardCharsets.UTF_8)), draft.pageNumber(),
                            vector, vector != null ? usedModel : null, vector != null ? vector.length : null
                    ));
                }
                vectorRepository.insertChunks(documentId, inserts);
                vectorRepository.updateIngestionStatus(documentId, "COMPLETED", null, usedModel, dimensions);
            } catch (Exception ex) {
                log.error("Async ingestion failed for document {}: {}", documentId, ex.getMessage(), ex);
                vectorRepository.updateIngestionStatus(documentId, "INDEXING_FAILED", ex.getMessage(), null, null);
            }
        });

        return initial;
    }

    public List<KnowledgeDocumentRecord> listDocuments(
            String documentType,
            String approvalStatus,
            Boolean activeOnly,
            int page,
            int size
    ) {
        return vectorRepository.listDocuments(documentType, approvalStatus, activeOnly, page, size);
    }

    public long countDocuments(String documentType, String approvalStatus, Boolean activeOnly) {
        return vectorRepository.countDocuments(documentType, approvalStatus, activeOnly);
    }

    public Optional<KnowledgeDocumentRecord> findDocument(UUID id) {
        return vectorRepository.findDocumentById(id);
    }

    @Transactional
    public Optional<KnowledgeDocumentRecord> approveDocument(UUID id, String approvedBy) {
        int updated = vectorRepository.approveDocument(id, approvedBy);
        return updated > 0 ? vectorRepository.findDocumentById(id) : Optional.empty();
    }

    @Transactional
    public Optional<KnowledgeDocumentRecord> rejectDocument(UUID id, String rejectedBy) {
        int updated = vectorRepository.rejectDocument(id, rejectedBy);
        return updated > 0 ? vectorRepository.findDocumentById(id) : Optional.empty();
    }

    @Transactional
    public boolean deactivateDocument(UUID id) {
        return vectorRepository.deactivateDocument(id) > 0;
    }

    public String extractText(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded document must not be empty");
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        if (name.endsWith(".pdf")) {
            try (PDDocument doc = Loader.loadPDF(file.getBytes())) {
                return new PDFTextStripper().getText(doc);
            }
        }
        return new String(file.getBytes(), StandardCharsets.UTF_8);
    }

    public List<String> chunkText(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        String normalized = text.replace("\r\n", "\n").strip();
        int maxChars = Math.max(200, chunkMaxChars);
        int overlap = Math.max(0, Math.min(chunkOverlapChars, maxChars / 3));
        List<String> chunks = new ArrayList<>();
        int start = 0;
        while (start < normalized.length()) {
            int end = Math.min(normalized.length(), start + maxChars);
            if (end < normalized.length()) {
                int breakPos = findNaturalBreak(normalized, start, end);
                if (breakPos > start + maxChars / 2) {
                    end = breakPos;
                }
            }
            String piece = normalized.substring(start, end).strip();
            if (!piece.isEmpty()) {
                chunks.add(piece);
            }
            if (end >= normalized.length()) {
                break;
            }
            start = Math.max(start + 1, end - overlap);
        }
        return chunks;
    }

    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded document must not be empty");
        }
        if (file.getSize() > maxFileBytes) {
            throw new IllegalArgumentException("Uploaded file exceeds maximum allowed size of " + maxFileBytes + " bytes");
        }
    }

    private List<ExtractedSegment> extractSegments(byte[] bytes, String contentFormat, String defaultTitle) throws IOException {
        List<ExtractedSegment> segments = new ArrayList<>();
        int totalChars = 0;

        if ("PDF".equals(contentFormat)) {
            try (PDDocument doc = Loader.loadPDF(bytes)) {
                PDFTextStripper stripper = new PDFTextStripper();
                int pageCount = doc.getNumberOfPages();
                for (int page = 1; page <= pageCount; page++) {
                    stripper.setStartPage(page);
                    stripper.setEndPage(page);
                    String pageText = stripper.getText(doc);
                    if (pageText != null && !pageText.isBlank()) {
                        String trimmed = pageText.replace("\r\n", "\n").strip();
                        if (totalChars + trimmed.length() > maxExtractedChars) {
                            trimmed = trimmed.substring(0, Math.max(0, maxExtractedChars - totalChars));
                        }
                        if (!trimmed.isEmpty()) {
                            segments.add(new ExtractedSegment(defaultTitle + " (Page " + page + ")", trimmed, page));
                            totalChars += trimmed.length();
                        }
                        if (totalChars >= maxExtractedChars) {
                            break;
                        }
                    }
                }
            }
            return segments;
        }

        String raw = new String(bytes, StandardCharsets.UTF_8).replace("\r\n", "\n").strip();
        if (raw.length() > maxExtractedChars) {
            raw = raw.substring(0, maxExtractedChars);
        }
        if (raw.isEmpty()) {
            return List.of();
        }

        if ("MARKDOWN".equals(contentFormat)) {
            String currentSection = defaultTitle;
            StringBuilder currentBody = new StringBuilder();
            for (String line : raw.split("\n")) {
                if (line.startsWith("#")) {
                    if (!currentBody.toString().isBlank()) {
                        segments.add(new ExtractedSegment(currentSection, currentBody.toString().strip(), null));
                        currentBody.setLength(0);
                    }
                    String heading = line.replaceFirst("^#+\\s*", "").strip();
                    if (!heading.isEmpty()) {
                        currentSection = heading.length() > 250 ? heading.substring(0, 250) : heading;
                    }
                } else {
                    currentBody.append(line).append('\n');
                }
            }
            if (!currentBody.toString().isBlank()) {
                segments.add(new ExtractedSegment(currentSection, currentBody.toString().strip(), null));
            }
        } else {
            segments.add(new ExtractedSegment(defaultTitle, raw, null));
        }
        return segments;
    }

    private List<ChunkDraft> chunkSegments(List<ExtractedSegment> segments) {
        List<ChunkDraft> drafts = new ArrayList<>();
        for (ExtractedSegment seg : segments) {
            for (String piece : chunkText(seg.text())) {
                drafts.add(new ChunkDraft(seg.sectionTitle(), piece, seg.pageNumber()));
            }
        }
        return drafts;
    }

    private List<float[]> generateEmbeddings(List<ChunkDraft> drafts) {
        if (embeddingService == null || !embeddingService.isAvailable() || drafts.isEmpty()) {
            return List.of();
        }
        List<float[]> allVectors = new ArrayList<>(drafts.size());
        int batchSize = Math.max(1, embeddingBatchSize);
        for (int i = 0; i < drafts.size(); i += batchSize) {
            int end = Math.min(drafts.size(), i + batchSize);
            List<String> batchTexts = drafts.subList(i, end).stream().map(ChunkDraft::text).toList();
            List<float[]> batchVectors = embeddingService.embedBatch(batchTexts);
            if (batchVectors.size() != batchTexts.size()) {
                return List.of();
            }
            allVectors.addAll(batchVectors);
        }
        return allVectors;
    }

    private static int findNaturalBreak(String text, int start, int end) {
        int paraBreak = text.lastIndexOf("\n\n", end);
        if (paraBreak > start) {
            return paraBreak;
        }
        int lineBreak = text.lastIndexOf('\n', end);
        if (lineBreak > start) {
            return lineBreak;
        }
        int sentenceBreak = text.lastIndexOf(". ", end);
        if (sentenceBreak > start) {
            return sentenceBreak + 1;
        }
        int spaceBreak = text.lastIndexOf(' ', end);
        return spaceBreak > start ? spaceBreak : end;
    }

    private static int estimateTokens(String text) {
        return Math.max(1, (text.length() + 3) / 4);
    }

    private static String detectContentFormat(String filename) {
        String lower = filename.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".pdf")) return "PDF";
        if (lower.endsWith(".md") || lower.endsWith(".markdown")) return "MARKDOWN";
        if (lower.endsWith(".csv")) return "CSV";
        if (lower.endsWith(".html") || lower.endsWith(".htm")) return "HTML";
        if (lower.endsWith(".json")) return "JSON";
        if (lower.endsWith(".txt")) return "TEXT";
        throw new IllegalArgumentException("Unsupported document format. Supported: PDF, MD, TXT, CSV, HTML, JSON");
    }

    private static String normalizeDocumentType(String documentType) {
        if (documentType == null || documentType.isBlank()) {
            return "MANUAL";
        }
        String normalized = documentType.strip().toUpperCase(Locale.ROOT);
        if (!ALLOWED_DOCUMENT_TYPES.contains(normalized)) {
            throw new IllegalArgumentException("Invalid documentType. Allowed: " + ALLOWED_DOCUMENT_TYPES);
        }
        return normalized;
    }

    private static String normalizeRequiredRole(String requiredRole) {
        if (requiredRole == null || requiredRole.isBlank()) {
            return "PUBLIC";
        }
        String normalized = requiredRole.strip().toUpperCase(Locale.ROOT);
        if (!"PUBLIC".equals(normalized) && !normalized.startsWith("ROLE_")) {
            normalized = "ROLE_" + normalized;
        }
        if (!ALLOWED_REQUIRED_ROLES.contains(normalized)) {
            throw new IllegalArgumentException("Invalid requiredRole. Allowed: " + ALLOWED_REQUIRED_ROLES);
        }
        return normalized;
    }

    private static String normalizeDocumentCode(String raw) {
        String code = raw.strip().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9_-]+", "_");
        code = code.replaceAll("^_+|_+$", "");
        if (code.isEmpty()) {
            code = "DOC_" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        }
        return code.length() > 100 ? code.substring(0, 100) : code;
    }

    private static String sanitizeFilename(String filename) {
        if (filename == null || filename.isBlank()) {
            return "document.txt";
        }
        String cleaned = filename.replace("\\", "/");
        int slash = cleaned.lastIndexOf('/');
        cleaned = slash >= 0 ? cleaned.substring(slash + 1) : cleaned;
        return cleaned.length() > 255 ? cleaned.substring(0, 255) : cleaned;
    }

    private static String stripExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot > 0 ? filename.substring(0, dot) : filename;
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
