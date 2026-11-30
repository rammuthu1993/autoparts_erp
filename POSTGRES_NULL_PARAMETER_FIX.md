# PostgreSQL nullable-parameter fix for ERP AI reports

## Problem

PostgreSQL rejected report SQL containing predicates such as:

```sql
(:fromDate IS NULL OR sale_date >= :fromDate)
```

When the bound value is SQL NULL, PostgreSQL may be unable to infer the parameter type for the `IS NULL` occurrence, producing:

`ERROR: could not determine data type of parameter $1`

## Change

`ErpBusinessToolService` now explicitly types nullable parameters in the null guards:

- `CAST(:fromDate AS date) IS NULL`
- `CAST(:toDate AS date) IS NULL`
- `CAST(:paymentMethod AS varchar) IS NULL`

Applied across the existing fixed, allow-listed ERP read queries in that service, including sales, purchases, payment breakdowns, expenses, returns, ledgers, inventory movements, cash sessions, daily closing, and audit search where the nullable filters are used.

The actual comparison values remain bound parameters. No user input is concatenated into SQL. The AI read-only datasource and separate authorization datasource are unchanged.

## Regression tests

Added `ErpBusinessToolServiceSqlBindingTest` to verify that sales summary and purchase payment summary SQL explicitly type nullable date and payment-method parameters.

## Verification

Attempted:

```powershell
.\mvnw.cmd -Dtest=ErpBusinessToolServiceSqlBindingTest test
```

The test could not execute in this environment because the Maven wrapper could not download Maven 3.10.0 from Maven Central. Compilation and test success are therefore not claimed.

## Local verification

Run from the project root on the user's machine:

```powershell
.\mvnw.cmd -Dtest=ErpBusinessToolServiceSqlBindingTest test
.\mvnw.cmd clean test
```

Then restart Spring Boot and retry `this week total sales`.
