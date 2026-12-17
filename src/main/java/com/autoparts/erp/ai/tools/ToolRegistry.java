package com.autoparts.erp.ai.tools;

import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Central registry of all supported read-only ERP business tools and their
 * required backend RBAC permissions.
 */
@Component
public class ToolRegistry {

    private final Map<String, ToolDefinition> definitions = new LinkedHashMap<>();

    public ToolRegistry() {
        // Products, Stock, Brands, Categories, Inventory
        register("STOCK_LOOKUP", "PRODUCT", "INVENTORY.VIEW", "Exact product stock and pricing details");
        register("PRODUCT_SEARCH", "PRODUCT", "PRODUCTS.VIEW", "Active product catalogue results");
        register("LATEST_PRODUCT", "PRODUCT", "PRODUCTS.VIEW", "Most recently added active products");
        register("PRODUCT_COUNT", "PRODUCT", "PRODUCTS.VIEW", "Active product count");
        register("CATEGORY_LIST", "PRODUCT", "CATEGORIES.VIEW", "Active product categories");
        register("BRAND_LIST", "PRODUCT", "BRANDS.VIEW", "Active product brands");
        register("LOW_STOCK", "PRODUCT", "INVENTORY.VIEW", "Products at or below minimum stock");
        register("STOCK_VALUATION", "PRODUCT", "INVENTORY.VIEW", "Current inventory valuation");
        register("CATEGORY_INVENTORY_VALUE", "PRODUCT", "INVENTORY.VIEW", "Inventory valuation by category");
        register("INVENTORY_MOVEMENTS", "PRODUCT", "INVENTORY.VIEW", "Inventory movement history");
        register("PRODUCT_NO_SALES", "PRODUCT", "SALES.VIEW", "Active products with no sales");
        register("PRODUCT_PRICE_HISTORY", "PRODUCT", "PRODUCTS.VIEW", "Product purchase and selling price history");
        register("UNIT_LIST", "PRODUCT", "PRODUCTS.VIEW", "Configured measurement units");
        register("PRODUCT_TAX_MAPPINGS", "TAX", "TAX_RATES.VIEW", "Product GST tax mappings");
    
        // Sales & Invoices
        register("SALES_SUMMARY", "SALES", "SALES.VIEW", "Completed sales invoice totals");
        register("SALES_MONTHLY_TREND", "SALES", "SALES.VIEW", "Monthly sales ranking and trends");
        register("SALES_INVOICE_SEARCH", "SALES", "SALES.VIEW", "Sales invoice search results");
        register("SALES_INVOICE_ITEMS", "SALES", "SALES.VIEW", "Products sold in sales invoices");
        register("SALES_TOP_PRODUCTS", "SALES", "SALES.VIEW", "Best-selling products by quantity");
        register("PRODUCT_TOP_REVENUE", "SALES", "SALES.VIEW", "Top products by sales revenue");
        register("SALES_PAYMENT_BREAKDOWN", "SALES", "SALES.VIEW", "Sales payment collections breakdown");
        register("SALES_LEDGER", "LEDGER", "SALES.VIEW", "Sales ledger entries");
        register("SALES_RETURN_SUMMARY", "SALES", "SALES_RETURNS.VIEW", "Sales return totals");
        register("SALES_REFUND_SUMMARY", "SALES", "SALES_RETURNS.VIEW", "Sales refund totals");
        register("SALES_CANCELLATION_SUMMARY", "SALES", "SALES.VIEW", "Cancelled sales invoices");
        register("PRODUCTS_MOVEMENTS", "SALES", "SALES.VIEW", "Find fast-moving products within a specified time period using configurable movement thresholds.");


        // Purchases & Supplier Credits
        register("PURCHASE_SUMMARY", "PURCHASE", "PURCHASES.VIEW", "Received purchase order totals");
        register("PURCHASE_SEARCH", "PURCHASE", "PURCHASES.VIEW", "Purchase order / invoice search results");
        register("PURCHASE_ITEMS", "PURCHASE", "PURCHASES.VIEW", "Products included in purchase orders");
        register("PURCHASE_TOP_PRODUCTS", "PURCHASE", "PURCHASES.VIEW", "Most purchased products by quantity");
        register("PURCHASE_PAYMENT_SUMMARY", "PURCHASE", "PURCHASES.VIEW", "Purchase payment totals");
        register("PURCHASE_LEDGER", "LEDGER", "PURCHASES.VIEW", "Purchase ledger entries");
        register("PURCHASE_RETURN_SUMMARY", "PURCHASE", "PURCHASE_RETURNS.VIEW", "Purchase return totals");
        register("SUPPLIER_CREDIT_SUMMARY", "SUPPLIER", "PURCHASE_RETURNS.VIEW", "Supplier credit summary");

        // Customers & Suppliers
        register("CUSTOMER_SEARCH", "CUSTOMER", "CUSTOMERS.VIEW", "Customer master results");
        register("CUSTOMER_COUNT", "CUSTOMER", "CUSTOMERS.VIEW", "Active customer count");
        register("CUSTOMER_TOP", "CUSTOMER", "CUSTOMERS.VIEW", "Top customers by sales value");
        register("CUSTOMER_TOP_BY_UNITS", "CUSTOMER", "CUSTOMERS.VIEW", "Top customers by units purchased");
        register("CUSTOMER_BALANCES", "CUSTOMER", "SALES.VIEW", "Outstanding customer receivable balances");
        register("CUSTOMER_LEDGER", "LEDGER", "CUSTOMERS.VIEW", "Customer ledger statement");
        register("SUPPLIER_SEARCH", "SUPPLIER", "SUPPLIERS.VIEW", "Supplier master results");
        register("SUPPLIER_COUNT", "SUPPLIER", "SUPPLIERS.VIEW", "Active supplier count");
        register("SUPPLIER_TOP", "SUPPLIER", "SUPPLIERS.VIEW", "Top suppliers by purchase volume");
        register("SUPPLIER_BALANCES", "SUPPLIER", "PURCHASES.VIEW", "Suppliers with outstanding payable balances");
        register("SUPPLIER_LEDGER", "LEDGER", "SUPPLIERS.VIEW", "Supplier ledger statement");

        // Expenses
        register("EXPENSE_SUMMARY", "EXPENSE", "EXPENSES.VIEW", "Active expense totals");
        register("EXPENSE_DETAILS", "EXPENSE", "EXPENSES.VIEW", "Recent expense entries");
        register("EXPENSE_BY_CATEGORY", "EXPENSE", "EXPENSES.VIEW", "Expenses grouped by category");
        register("EXPENSE_CATEGORY_LIST", "EXPENSE", "EXPENSES.VIEW", "Active expense categories");

        // Cash Register & Daily Closing
        register("CASH_SESSION_STATUS", "CASH", "CASH_REGISTER.VIEW", "Cash register session status");
        register("CASH_SESSION_SUMMARY", "CASH", "CASH_REGISTER.VIEW", "Cash register session summary");
        register("CASH_MOVEMENTS", "CASH", "CASH_REGISTER.VIEW", "Cash register in/out movements");
        register("DAILY_CLOSING_SUMMARY", "CASH", "DAILY_CLOSING.VIEW", "Daily closing records");

        // Tax, Reports, Admin, Audit
        register("TAX_RATE_LIST", "TAX", "TAX_RATES.VIEW", "Active GST tax rates");
        register("REPORTS_OVERVIEW", "REPORTS", "REPORTS.VIEW", "Today's ERP business overview");
        register("USER_LIST", "ADMIN", "USERS.VIEW", "System users and assigned roles");
        register("ROLE_LIST", "ADMIN", "ROLES.VIEW", "System roles");
        register("PERMISSION_LIST", "ADMIN", "ROLES.VIEW", "Enabled system permissions");
        register("SETTINGS_SUMMARY", "ADMIN", "SETTINGS.BUSINESS.VIEW", "Business, invoice, and financial year settings");
        register("AUDIT_SEARCH", "AUDIT", "AUDIT_LOGS.VIEW", "Audit event history");
    }

    private void register(String name, String domain, String permission, String description) {
        definitions.put(name, new ToolDefinition(name, domain, permission, description));
    }

    public Optional<ToolDefinition> find(String name) {
        return name == null ? Optional.empty() : Optional.ofNullable(definitions.get(name));
    }

    public Collection<ToolDefinition> all() {
        return definitions.values();
    }
}
