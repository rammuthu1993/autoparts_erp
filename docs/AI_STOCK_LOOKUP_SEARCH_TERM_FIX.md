# AI stock lookup search-term fix

## Root cause
`BusinessQueryPlanner.extractIdentifier()` previously matched the first token with four or more letters/digits. For `Show the current stock of GAP-000001`, it therefore selected `Show` instead of the product code. The database query then correctly returned zero rows for `Show`.

## Change
The identifier matcher now requires at least one digit, preventing ordinary command words from being treated as product identifiers. Regression tests cover both `GAP-000001` and `BP-FRONT-001` in natural-language stock questions.

## Expected plan
- operation: `STOCK_LOOKUP`
- searchTerm: `GAP-000001`

The SQL, datasource configuration, and permissions are unchanged.
