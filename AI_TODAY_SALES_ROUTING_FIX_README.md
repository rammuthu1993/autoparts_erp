# AI Assistant – Today Sales Routing Fix

## Root cause addressed
The production graph routes through `ErpAiHybridIntentRouter`. The earlier patch only adjusted the deterministic classifier. The router processes pending clarification slots before normal classification, so a stale pending slot could intercept a date-based sales aggregate.

## Changes
- Added a priority deterministic route in `ErpAiHybridIntentRouter` before pending-slot resolution.
- Normalizes `to day` and `to-day` to `today`.
- Routes date-qualified sales/revenue questions to `SALES_SUMMARY` before invoice-search routing.
- Added router tests for `to day sales` and `today sales`.
- Retains existing classifier normalization and date-range extraction.

## Apply
Extract this patch at the backend project root, preserving paths.

## Verify
Run:
```powershell
.\mvnw.cmd -Dtest=ErpAiHybridIntentRouterTest,ErpAiIntentClassifierTest test
.\mvnw.cmd clean test
```

After restarting the backend, `to day sales` must log `priority date-sales route` with `intent=SALES_SUMMARY`, then execute `SalesLookupTool.getSalesSummary`, not `SalesLookupTool.searchSales`.

If the old no-invoices message persists, the running backend is not using this patched code or another deployment/artifact handles the request. Capture `ERP AI final classification` and `priority date-sales route` logs.

## Verification status
Maven tests were not run here because Maven is not installed and network access is unavailable. Do not treat this as build-verified until the commands above pass.
