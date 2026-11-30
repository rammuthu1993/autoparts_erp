AI test-suite reset based on the uploaded 2026-11-29 project ZIP.

The AI test source directory was replaced with focused tests for classes that exist
in the current production AI architecture. Legacy tests that referenced removed
LangGraph4j/old AI packages were intentionally excluded.

Copy src/test/java/com/autoparts/erp/ai into the matching project path.
This is a test-source patch, not a full application ZIP.

Run with JDK 25:
  .\\mvnw.cmd clean test

This package has not been compiled in the user's Windows/JDK 25 environment.
