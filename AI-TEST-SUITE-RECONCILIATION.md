# Reconciled AI test suite

This archive is based on the uploaded Autoparts ERP project.

Changes:
- Preserved all non-AI test sources unchanged.
- Consolidated retained AI test source files directly under
  `src/test/java/com/autoparts/erp/ai/`.
- Kept each Java test's existing package declaration to preserve package
  access and avoid changing its Java namespace.
- Removed duplicate test classes (one retained implementation per fully
  qualified class name).
- Removed AI tests whose imports reference classes absent from the current
  `src/main/java` source tree, including the obsolete LangGraph-era test
  group.

Important:
- This is a source-level reconciliation, not a successful Maven test run.
- Run `./mvnw clean test` (or `mvnw.cmd clean test` on Windows) and share
  any remaining compiler/test output for the next correction pass.
