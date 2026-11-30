# Spring AI ERP business-query improvements

This patch keeps the existing Spring AI `ChatClient` orchestration. It does not add LangGraph, LangChain, or a second agent framework.

## Changes

- Added deterministic routing before LLM planning for clearly phrased ERP questions. A false `UNSUPPORTED` classification from the model no longer blocks a known, registered operation.
- Added exact product stock lookup (`STOCK_LOOKUP`) using the product code or part number and the `INVENTORY.VIEW` permission.
- Added customer/supplier ledger and sales/purchase ledger read operations.
- Added expense category, role, permission catalogue, settings summary, and current-day reports overview operations.
- Expanded ERP intent vocabulary for ledgers, analytics, reports, settings, roles, permissions, tax setup, returns, and master data.
- Removed stock quantity fields from ordinary product search results. Stock figures are now available only through inventory-authorized operations.
- Settings summary additionally checks invoice-settings and financial-year-settings view permissions.
- Added deterministic routing tests for representative domains and the original `GAP-000001` request.

## Supported read-only business query families

Products and catalogue; exact stock, low stock, valuation and movements; sales, invoice search, top products and payment breakdown; purchases and purchase payments; customer and supplier masters, counts and balances; customer/supplier and sales/purchase ledger views; expenses and expense categories; sales returns/refunds/cancellations; purchase returns and supplier credits; cash register sessions; daily closing; GST tax rates; roles and permissions; non-secret business/invoice/financial-year settings; current-day report overview; audit search.

## Safety boundaries

- This patch adds read-only query capabilities. It does not enable AI-created or AI-executed sales, purchase, inventory adjustment, payment, return, cash-session, closing, user, role, permission, or settings mutations.
- SQL remains fixed in the Java operation switch; user input is bound as parameters.
- Every operation has an explicit permission mapping. The database role used by the AI datasource must remain read-only.
- Product search no longer exposes inventory quantities under `PRODUCTS.VIEW`; stock lookups require `INVENTORY.VIEW`.
- Settings summary requires business profile, invoice settings, and financial year view permissions.

## Verification status

The source files and migration schemas were inspected and operation/permission/switch coverage was statically checked. Maven compilation and JUnit execution could not be completed in this environment: the wrapper attempted to download Maven 3.10.0 and the download failed. Run `mvnw.cmd clean test` locally before merging. The new SQL should also be exercised against a database migrated through the project's latest Flyway migration.

## Important scope note

No finite set of query templates can guarantee answers to every possible natural-language question. New report types, filters, and metrics must be added as explicit allow-listed operations with verified SQL and permission mappings. Questions requiring explanation of business procedures should use the existing approved-document RAG path, not guess from transaction data.
