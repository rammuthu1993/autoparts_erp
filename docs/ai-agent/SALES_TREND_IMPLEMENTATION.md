# Sales Trend Capability – Initial Implementation

## Status
Implemented in the graph-dispatched AI tool path. Build/test execution is pending in an environment with the configured Maven distribution available.

## Supported questions
- Show daily sales trend.
- Show weekly sales trend.
- Show monthly sales trend.
- Show yearly sales trend.
- Show sales trend by day/week/month/year.
- Show sales trend for an explicit ISO date range (`YYYY-MM-DD`).

## Execution path
`ErpAiIntentClassifier` → `ErpAiGraphNodes.routeIntent` → `ErpAiGraphNodes.executeWithContext` → `ReportLookupTool.getSalesTrend` → `aiToolJdbcTemplate`.

## Data and definitions
- Source table: `sales`.
- Included status: `COMPLETED` only.
- Revenue: `SUM(sales.grand_total)`.
- Collections: `SUM(sales.paid_amount)`.
- Outstanding: `SUM(sales.balance_amount)`.
- Invoice count: count of completed sales records.
- Average invoice value: revenue divided by invoice count, rounded to 2 decimal places.
- Empty periods are returned as zero-valued buckets.
- Default windows: 30 days for daily, 12 weeks for weekly, 12 months for monthly, and 5 years for yearly.
- Default end date: current application-server date.
- Default granularity: monthly.

## Authorization
Restricted to `ROLE_ADMIN` and `ROLE_MANAGER`, matching the existing executive KPI/report access policy.

## Limitations
- This is a textual trend response, not yet a frontend chart payload.
- Relative date phrases such as "last month" and "this quarter" are not yet translated into exact date ranges by this deterministic intent path.
- No purchase, expense, collection-method or return trend is implemented by this capability.
- Revenue is gross completed invoice total as stored in `sales.grand_total`; it is not profit or net revenue.
- Confirm business timezone and accounting-period conventions before production sign-off.

## Verification still required
Run the classifier tests and full Maven suite, then execute live PostgreSQL checks for daily, weekly, monthly and yearly grouping, empty periods, boundary dates and role denial.
