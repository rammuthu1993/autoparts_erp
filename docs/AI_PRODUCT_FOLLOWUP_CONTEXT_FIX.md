# AI product follow-up context fix

## Problem

A follow-up such as `tell minimum stock` contains no product identifier. The planner previously sent it to the LLM classifier. If the provider returned an empty response, planning failed and the user received the generic unsupported response, even though the preceding turn had identified a product.

## Change

`BusinessQueryPlanner` now checks the bounded, owner-scoped conversation history before invoking the LLM. For supported product stock attribute follow-ups, it extracts the most recent SKU/part-number-shaped identifier from the history and creates the fixed `STOCK_LOOKUP` plan.

The current stock row is always re-read from the permission-checked ERP datasource. Historical message content is used only to recover the entity identifier; historical quantities/prices are not reused as current facts.

`ChatOrchestrator` formats minimum stock, available stock, selling price and purchase price follow-ups deterministically from the newly retrieved row.

## Supported follow-up phrases

- minimum stock / min stock / minimum quantity / reorder level
- available stock / available quantity / how much available
- current stock / stock quantity
- selling price
- purchase price

## Security

- Conversation history is retrieved from the conversation already checked against the authenticated owner.
- Only a bounded identifier matching the existing SKU/part-number pattern is extracted.
- The identifier is passed as a bind parameter to the existing fixed SQL operation.
- `ErpBusinessToolService` still checks the operation permission on every execution.
- No LLM-generated SQL, table name, column name or permission is accepted.

## Verification

Added planner routing tests for minimum-stock follow-up, available-stock follow-up, and missing product context. Run `mvn clean test` in the project's Java 25 development environment.
