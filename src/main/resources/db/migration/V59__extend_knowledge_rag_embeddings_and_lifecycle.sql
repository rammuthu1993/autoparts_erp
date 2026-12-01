-- Phase 4: Extend knowledge_documents and knowledge_chunks for ingestion lifecycle,
-- additional text formats (CSV, HTML, JSON), PDF page numbers, and embedding vectors.
-- Forward-only migration.

ALTER TABLE knowledge_documents
    ADD COLUMN IF NOT EXISTS ingestion_status VARCHAR(30) NOT NULL DEFAULT 'COMPLETED',
    ADD COLUMN IF NOT EXISTS ingestion_error TEXT,
    ADD COLUMN IF NOT EXISTS embedding_model VARCHAR(120),
    ADD COLUMN IF NOT EXISTS embedding_dimensions INTEGER,
    ADD COLUMN IF NOT EXISTS embedding_version INTEGER NOT NULL DEFAULT 1;

ALTER TABLE knowledge_documents
    DROP CONSTRAINT IF EXISTS knowledge_documents_content_format_check;

ALTER TABLE knowledge_documents
    ADD CONSTRAINT knowledge_documents_content_format_check
    CHECK (content_format IN ('MARKDOWN', 'TEXT', 'PDF', 'CSV', 'HTML', 'JSON'));

ALTER TABLE knowledge_documents
    DROP CONSTRAINT IF EXISTS chk_knowledge_docs_ingestion_status;

ALTER TABLE knowledge_documents
    ADD CONSTRAINT chk_knowledge_docs_ingestion_status
    CHECK (ingestion_status IN (
        'UPLOADED', 'VALIDATING', 'EXTRACTING', 'CHUNKING',
        'EMBEDDING', 'INDEXING', 'COMPLETED',
        'VALIDATION_FAILED', 'EXTRACTION_FAILED', 'EMBEDDING_FAILED', 'INDEXING_FAILED'
    ));

ALTER TABLE knowledge_chunks
    ADD COLUMN IF NOT EXISTS page_number INTEGER,
    ADD COLUMN IF NOT EXISTS embedding DOUBLE PRECISION[],
    ADD COLUMN IF NOT EXISTS embedding_model VARCHAR(120),
    ADD COLUMN IF NOT EXISTS embedding_dimensions INTEGER;

CREATE INDEX IF NOT EXISTS idx_knowledge_chunks_embedding_meta
    ON knowledge_chunks(embedding_model, embedding_dimensions)
    WHERE active = TRUE AND embedding IS NOT NULL;
