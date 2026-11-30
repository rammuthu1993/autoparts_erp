# ERP domain-independent intent routing fix

## What changed

- `IntentUnderstandingService` now checks the CURRENT message for ERP and knowledge-domain terms before sending it to the LLM with conversation history.
- ERP domain matching supports common regular plurals (supplier/suppliers, customer/customers, invoice/invoices, etc.) and includes broader ERP domains such as warehouse, transfer, adjustment, quotation, delivery, receipt, collection, payables/receivables, discount/pricing, barcode, units, audit, users, employees, branches and bank.
- Existing policy/knowledge terms retain precedence over ERP terms.
- Added tests covering independent questions across multiple ERP domains while previous product-stock context is present.
- Added a supplier-count query-planner routing regression test.

## Expected behavior

A previous product-stock conversation may supply entity context only for a genuine follow-up such as "tell available stock". A new current question naming another ERP domain (for example supplier count, customer count, purchase invoices, sales returns, expense totals, cash register, tax rates, warehouse stock or audit logs) is classified from that current message and routed as a new ERP request.

## Important scope

This change fixes **intent/domain selection**, not missing business operations. The query planner and `ErpBusinessToolService` still need a registered operation, explicit permission mapping and verified read-only SQL implementation for each report. If a domain is recognized but no approved operation exists, the assistant must safely report it as unsupported rather than fabricate data.

## Verification

Attempted:

`bash mvnw -Dtest=IntentUnderstandingCurrentDomainTest,BusinessQueryPlannerRoutingTest test`

Could not run because Maven Wrapper could not download Maven 3.10.0 from Maven Central in this environment. Please run on your Windows project:

` .\mvnw.cmd -Dtest=IntentUnderstandingCurrentDomainTest,BusinessQueryPlannerRoutingTest test `
