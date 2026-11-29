# Business Question Coverage – Source Audit

This is a source-level implementation map, not a claim that every question has passed live
database validation.

## Existing operation groups

| Domain | Existing operations/tools |
|---|---|
| Product | Search, count, details, stock, minimum stock, available quantity, low stock, comparison |
| Inventory | Product movement history/summary, date-range movements, recent movements, adjustments |
| Sales | Search, details, date range, by customer, summary, status |
| Purchase | Search, details, date range, by supplier, summary, status |
| Customer | Search, details, sales history, outstanding, **new total count** |
| Supplier | Search, details, purchase history, purchase summary, **new total count** |
| Returns | Sales/purchase return search and details, return summary |
| Finance | Cash register status, open registers, expense summary/category, daily closing, cash discrepancies |
| Reports | KPI summary, ABC/XYZ inventory, customer RFM, reconciliation discrepancies, COGS limitation explanation |
| Audit | Audit log search, AI tool run history |
| Knowledge | Approved knowledge retrieval and citation validation |

## Added deterministic count coverage

- `How many suppliers?`, `Count suppliers`, `Total number of suppliers`, `How many vendors?`
  -> `SUPPLIER_COUNT` -> `SupplierLookupTool.countSuppliers()`.
- `How many customers?`, `Count customers`, `Total number of customers`
  -> `CUSTOMER_COUNT` -> `CustomerLookupTool.countCustomers()`.
- Product count remains `PRODUCT_COUNT`.

The supplier and customer count methods count all rows in their respective tables. If the business wants
active-only or non-deleted semantics, that must be explicitly agreed and encoded as a filter.

## Date handling

`BusinessDateRangeResolver` supports today (including the common `to day` spacing typo), yesterday,
last 7 days, last 30 days, this/last week, this/last month, this/last calendar year, this financial year
and previous financial year. It uses the configured business timezone and financial-year start month.

## Known gaps requiring schema/business-rule verification

- Active/inactive supplier and customer counts.
- Sales and purchase invoice counts by status.
- Customer and supplier ledger statements with opening/running/closing balances.
- Receivables and payables ageing.
- Payment allocation and unallocated payment analysis.
- Cash-register movement history.
- Refund-to-return and supplier-credit reconciliation.
- Historical stock snapshots and stock valuation.
- Product/category/brand/cashier analytics where the current report tools do not expose the required grouping.
- Forecasts and what-if scenarios.
- General multi-domain investigations beyond the bounded primary/secondary operation execution.

Do not mark a question as supported until its intent, parameters, authorization, SQL, calculation,
empty-result behavior and response are verified end-to-end against the live schema.
