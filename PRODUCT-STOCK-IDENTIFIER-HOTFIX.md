# Product stock identifier hotfix

## What changed
- `ChatOrchestrator` now logs the final operation and `searchTerm` immediately before the business query.
- For an explicit identifier in a current stock question, the orchestrator overrides a stale planner identifier with the identifier in the current message.
- After execution, it verifies that the returned `product_code` or `part_no` matches the requested identifier. If not, it refuses to display another product's stock.

## Expected verification
Run:
```powershell
.\\mvnw.cmd -Dtest=BusinessQueryPlannerRoutingTest test
.\\mvnw.cmd clean test
```

Then deploy/restart the exact rebuilt application and submit:
```json
{
  "conversationId": "0e7506c3-5393-42f0-9f13-a0d1a74012ad",
  "message": "Show the current stock of GAP-000003"
}
```

Inspect the server log for:
```text
Executing ERP business query. operation=STOCK_LOOKUP, searchTerm=GAP-000003
```

If the requested product does not exist, the API should report no matching record. It must never show stock for `GAP-000001`.

## Verification limitation
The source patch is prepared, but Maven compilation and tests have not been executed in this environment. The earlier focused planner test passed in the user's environment, but that does not prove the currently running server has been rebuilt and restarted with this patch.
