# Plan 3 — Approved-document RAG

## Delivered in this source package

Plan 3 adds an initial production-oriented PostgreSQL full-text RAG path on top of Plan 2:

- PDF (PDFBox), Markdown and TXT ingestion, capped at 10 MB.
- SHA-256 file and chunk fingerprints.
- Paragraph/heading-aware chunking with bounded chunk size and overlap.
- New documents and chunks are stored inactive with `PENDING_APPROVAL`.
- Admin approval activates a version and its chunks; approving a replacement deactivates the previous active version.
- Retrieval uses PostgreSQL `tsvector`/GIN full-text search, not model-generated SQL.
- Retrieval is restricted to active, approved, effective documents and the caller's `required_role` (or `PUBLIC`).
- Chat answers are composed only from retrieved excerpts; the response appends document title/version/section references.
- Prompt-injection defense treats retrieved text as untrusted evidence, not instructions.
- Ingestion is restricted to ADMIN/MANAGER; approval is restricted to ADMIN.
- Knowledge ingestion/approval uses the primary application datasource. Search uses the dedicated AI reader datasource.

## API

### Ingest

`POST /api/v1/ai/knowledge/documents` (multipart form; ADMIN or MANAGER)

Fields:
- `documentCode`
- `title`
- `documentType`: POLICY, MANUAL, SOP, GUIDELINE, HANDBOOK, SPECIFICATION, FAQ
- `requiredRole`: PUBLIC, ROLE_ADMIN, ROLE_MANAGER, ROLE_CASHIER
- `file`: PDF, MD or TXT, maximum 10 MB

Returns HTTP 202 with `documentId` and `PENDING_APPROVAL`. Uploaded content is not searchable until an administrator approves it.

### Approve

`POST /api/v1/ai/knowledge/documents/{id}/approve` (ADMIN only)

Returns HTTP 204. Approval activates the selected version and deactivates the previous active version for that document code.

## Database and reader permissions

Existing V32 and V33 migrations already define `knowledge_documents`, `knowledge_chunks`, PostgreSQL full-text vector, GIN index, approval status, and effective dates. They are not edited. The Plan 2 reader grants script now includes SELECT on both knowledge tables. Apply the updated script to the dedicated AI reader role.

## Retrieval semantics and limitations

This first Plan 3 delivery uses PostgreSQL full-text retrieval (lexical search). It does not claim vector embeddings or semantic vector search: the configured Sarvam chat model is not assumed to expose a compatible embedding API, and no embedding model/provider has been configured. Hybrid/vector retrieval should be added only after selecting and verifying an embedding provider, vector dimension, model versioning, and pgvector deployment.

The source citation list identifies every retrieved evidence chunk; it does not constitute sentence-level entailment verification. The LLM is instructed to answer only from excerpts and abstain when they are insufficient. A later hardening pass should add claim-level citation validation and a document review/list/reject API.

PDF extraction is text-based; scanned/image-only PDFs require OCR and currently return a no-searchable-text error. Ingestion version assignment is automatic per document code. Access control is role-based according to the existing V32 schema; it is not per-document user ACL or tenant isolation.

No ERP business operation is executed by the RAG layer. Live transactional questions continue through Plan 2's fixed, permission-checked business tools.
