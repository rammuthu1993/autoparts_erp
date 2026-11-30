package com.autoparts.erp.ai.rag.application;

import com.autoparts.erp.ai.rag.persistence.KnowledgeRepository;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
public class KnowledgeIngestionService {

    private static final long MAX_FILE_BYTES = 10L * 1024 * 1024;
    private static final int MAX_EXTRACTED_CHARS = 2_000_000;
    private static final Set<String> SUPPORTED_TYPES = Set.of(
            "POLICY", "MANUAL", "SOP", "GUIDELINE", "HANDBOOK", "SPECIFICATION", "FAQ"
    );
    private static final Set<String> SUPPORTED_ROLES = Set.of(
            "PUBLIC", "ROLE_ADMIN", "ROLE_MANAGER", "ROLE_CASHIER"
    );

    private final KnowledgeRepository repository;
    private final KnowledgeChunker chunker;

    public KnowledgeIngestionService(
            KnowledgeRepository repository,
            KnowledgeChunker chunker
    ) {
        this.repository = Objects.requireNonNull(repository);
        this.chunker = Objects.requireNonNull(chunker);
    }

    /**
     * Parses and validates the upload before opening the short database
     * transaction used by the repository.
     */
    public UUID ingest(
            String code,
            String title,
            String type,
            String requiredRole,
            MultipartFile file,
            String username
    ) {
        String normalizedCode = requireText(code, "documentCode", 100).toUpperCase(Locale.ROOT);
        String normalizedTitle = requireText(title, "title", 250);
        String normalizedType = normalizeAllowed(type, SUPPORTED_TYPES, "documentType");
        String normalizedRole = normalizeAllowed(requiredRole, SUPPORTED_ROLES, "requiredRole");
        String createdBy = requireText(username, "username", 200);

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("A non-empty document is required");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new IllegalArgumentException("Document exceeds the 10 MB upload limit");
        }

        String fileName = safeFileName(file.getOriginalFilename());
        String extension = extension(fileName);
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException exception) {
            throw new IllegalArgumentException("Could not read the uploaded document", exception);
        }
        if (bytes.length == 0 || bytes.length > MAX_FILE_BYTES) {
            throw new IllegalArgumentException("Invalid document size");
        }

        ExtractedDocument extracted = extract(extension, bytes);
        String content = extracted.text().strip();
        if (content.isEmpty()) {
            throw new IllegalArgumentException("No searchable text was extracted from the document");
        }
        if (content.length() > MAX_EXTRACTED_CHARS) {
            throw new IllegalArgumentException("Extracted document text exceeds the processing limit");
        }

        List<KnowledgeChunker.Chunk> chunks = chunker.chunk(content);
        if (chunks.isEmpty()) {
            throw new IllegalArgumentException("Document did not produce searchable chunks");
        }

        return repository.createPendingDocument(
                normalizedCode,
                normalizedTitle,
                normalizedType,
                extracted.format(),
                1,
                normalizedRole,
                fileName,
                sha256(bytes),
                bytes.length,
                createdBy,
                chunks
        );
    }

    private static ExtractedDocument extract(String extension, byte[] bytes) {
        try {
            return switch (extension) {
                case "pdf" -> new ExtractedDocument("PDF", extractPdf(bytes));
                case "md" -> new ExtractedDocument("MARKDOWN", decodeUtf8(bytes));
                case "txt" -> new ExtractedDocument("TEXT", decodeUtf8(bytes));
                default -> throw new IllegalArgumentException(
                        "Only PDF, Markdown and TXT files are supported"
                );
            };
        } catch (IOException exception) {
            throw new IllegalArgumentException("Could not parse the uploaded document", exception);
        }
    }

    private static String extractPdf(byte[] bytes) throws IOException {
        if (bytes.length < 5 || bytes[0] != '%' || bytes[1] != 'P'
                || bytes[2] != 'D' || bytes[3] != 'F' || bytes[4] != '-') {
            throw new IllegalArgumentException("Uploaded file is not a valid PDF");
        }

        try (PDDocument document = Loader.loadPDF(bytes)) {
            if (document.isEncrypted()) {
                throw new IllegalArgumentException("Password-protected PDFs are not supported");
            }
            if (document.getNumberOfPages() > 500) {
                throw new IllegalArgumentException("PDF exceeds the 500-page processing limit");
            }
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            stripper.setLineSeparator("\n");
            return stripper.getText(document);
        }
    }

    private static String decodeUtf8(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException exception) {
            throw new IllegalArgumentException("Text document must use valid UTF-8 encoding", exception);
        }
    }

    private static String safeFileName(String originalName) {
        if (originalName == null || originalName.isBlank()) {
            throw new IllegalArgumentException("Uploaded filename is required");
        }
        String normalized = originalName.replace('\\', '/');
        String name = normalized.substring(normalized.lastIndexOf('/') + 1)
                .replaceAll("[\\p{Cntrl}]", "")
                .strip();
        if (name.isEmpty() || name.length() > 255 || name.equals(".") || name.equals("..")) {
            throw new IllegalArgumentException("Invalid uploaded filename");
        }
        return name;
    }

    private static String extension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            throw new IllegalArgumentException("File extension is required");
        }
        return fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static String requireText(String value, String field, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        String normalized = value.strip();
        if (normalized.length() > maxLength) {
            throw new IllegalArgumentException(field + " exceeds maximum length");
        }
        return normalized;
    }

    private static String normalizeAllowed(String value, Set<String> allowed, String field) {
        String normalized = requireText(value, field, 40).toUpperCase(Locale.ROOT);
        if (!allowed.contains(normalized)) {
            throw new IllegalArgumentException("Unsupported " + field);
        }
        return normalized;
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(bytes)
            );
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 algorithm is unavailable", exception);
        }
    }

    private record ExtractedDocument(String format, String text) {
    }
}
