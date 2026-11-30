# Deterministic stock lookup response

## Problem
The stock query returned a verified row, but `ChatOrchestrator.summarize` always called the chat model to format it. When the model provider returned null or blank content, the API displayed a formatting fallback despite having valid stock data.

## Change
For `BusinessOperation.STOCK_LOOKUP`, `ChatOrchestrator` now formats the first verified row directly. Other ERP operations retain the existing LLM summarization flow. The formatter only displays values returned by the SQL query; it does not calculate or infer inventory values.

## Expected response
The `GAP-000001` record supplied by the user should render its stored values: Brake Pad (Front), part number BP-FRONT-001, current stock 69 PCS, available stock 69 PCS, minimum stock 3 PCS, quarantine 0 PCS, scrap 0 PCS.

## Verification
Run `mvn clean test`, restart the application, and retry `Show the current stock of GAP-000001`. Confirm the planner logs `searchTerm=GAP-000001` and the query log reports `resultCount=1`. Maven tests were not run when this patch was prepared.
