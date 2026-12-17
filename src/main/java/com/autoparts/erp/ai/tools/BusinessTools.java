package com.autoparts.erp.ai.tools;

import com.autoparts.erp.ai.security.AiSecurityService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Types;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Executes permission-checked, parameterized read-only ERP queries across
 * all business modules (sales, purchases, invoices, products, stock, ledger,
 * expenses, customers, suppliers, brands, categories, cash register, tax, reports).
 */
@Service
public class BusinessTools {

    private final NamedParameterJdbcTemplate jdbc;
    private final ToolRegistry registry;
    private final AiSecurityService security;

    public BusinessTools(
            @Qualifier("aiNamedParameterJdbcTemplate") NamedParameterJdbcTemplate jdbc,
            ToolRegistry registry,
            AiSecurityService security
    ) {
        this.jdbc = jdbc;
        this.registry = registry;
        this.security = security;
    }

    public ToolResult execute(ToolInvocation invocation, AiSecurityService.AiUser user) {
        ToolDefinition def = registry.find(invocation.toolName())
                .orElseThrow(() -> new IllegalArgumentException("Unsupported ERP tool: " + invocation.toolName()));

        security.requirePermission(user.subject(), def.requiredPermission());
        if ("SETTINGS_SUMMARY".equals(def.name())) {
            security.requirePermission(user.subject(), "SETTINGS.INVOICE.VIEW");
            security.requirePermission(user.subject(), "SETTINGS.FINANCIAL_YEAR.VIEW");
        }

        String rawTerm = invocation.searchTerm() == null ? "" : invocation.searchTerm().trim();
        String likeTerm = rawTerm.isBlank() ? "%%" : "%" + rawTerm.toLowerCase() + "%";
        int limit = Math.max(1, Math.min(invocation.limit() <= 0 ? 20 : invocation.limit(), 100));

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("rawTerm", rawTerm)
                .addValue("term", likeTerm)
                .addValue("limit", limit)
                .addValue("fromDate", invocation.dateFrom(), Types.DATE)
                .addValue("toDate", invocation.dateTo(), Types.DATE)
                .addValue("paymentMethod",
                        invocation.paymentMethod() == null || invocation.paymentMethod().isBlank()
                                ? null : invocation.paymentMethod().trim(),
                        Types.VARCHAR);

        List<Map<String, Object>> rows = jdbc.queryForList(sqlFor(def.name()), params);
        return new ToolResult(def.name(), def.domain(), def.description(), rows);
    }

    private static String sqlFor(String toolName) {
        return switch (toolName) {
            case "STOCK_LOOKUP" -> """
                    SELECT product_code,part_no,name,brand_id,category_id,qty,minimum_stock,quarantine_qty,scrap_qty,
                      GREATEST(qty-quarantine_qty-scrap_qty,0) AS available_qty,unit,selling_price,purchase_price
                    FROM products
                    WHERE active=TRUE AND (LOWER(product_code)=LOWER(:rawTerm) OR LOWER(part_no)=LOWER(:rawTerm))
                    ORDER BY name LIMIT 1
                    """;
            case "PRODUCT_SEARCH" -> """
                    SELECT p.product_code,p.part_no,p.name,b.name AS brand,c.name AS category,p.selling_price,p.purchase_price,p.unit
                    FROM products p JOIN product_brands b ON b.id=p.brand_id JOIN product_categories c ON c.id=p.category_id
                    WHERE p.active=TRUE AND (:term='%%' OR LOWER(p.name) LIKE :term OR LOWER(p.product_code) LIKE :term OR LOWER(p.part_no) LIKE :term)
                    ORDER BY p.name LIMIT :limit
                    """;
            case "LATEST_PRODUCT" -> """
                    SELECT p.product_code,p.part_no,p.name,b.name AS brand,c.name AS category,
                      p.selling_price,p.purchase_price,p.unit,p.created_at
                    FROM products p JOIN product_brands b ON b.id=p.brand_id JOIN product_categories c ON c.id=p.category_id
                    WHERE p.active=TRUE
                    ORDER BY p.created_at DESC,p.id DESC LIMIT :limit
                    """;
            case "PRODUCT_COUNT" -> "SELECT COUNT(*) AS active_product_count FROM products WHERE active=TRUE";
            case "CATEGORY_LIST" -> "SELECT name,description,active FROM product_categories WHERE active=TRUE AND (:term='%%' OR LOWER(name) LIKE :term) ORDER BY name LIMIT :limit";
            case "BRAND_LIST" -> "SELECT name,description,active FROM product_brands WHERE active=TRUE AND (:term='%%' OR LOWER(name) LIKE :term) ORDER BY name LIMIT :limit";
            case "LOW_STOCK" -> """
                    SELECT product_code,part_no,name,qty,minimum_stock,quarantine_qty,scrap_qty,
                      GREATEST(qty-quarantine_qty-scrap_qty,0) AS available_qty,unit
                    FROM products WHERE active=TRUE AND GREATEST(qty-quarantine_qty-scrap_qty,0)<=minimum_stock
                    ORDER BY available_qty,name LIMIT :limit
                    """;
            case "STOCK_VALUATION" -> """
                    SELECT COUNT(*) AS active_products,COALESCE(SUM(qty*purchase_price),0) AS gross_cost_value,
                      COALESCE(SUM(GREATEST(qty-quarantine_qty-scrap_qty,0)*purchase_price),0) AS available_stock_cost_value,
                      COALESCE(SUM(GREATEST(qty-quarantine_qty-scrap_qty,0)*selling_price),0) AS available_stock_retail_value
                    FROM products WHERE active=TRUE
                    """;
            case "CATEGORY_INVENTORY_VALUE" -> """
                    SELECT c.name AS category,COUNT(*) AS product_count,COALESCE(SUM(p.qty),0) AS total_units,
                      COALESCE(SUM(GREATEST(p.qty-p.quarantine_qty-p.scrap_qty,0)*p.purchase_price),0) AS stock_cost_value,
                      COALESCE(SUM(GREATEST(p.qty-p.quarantine_qty-p.scrap_qty,0)*p.selling_price),0) AS stock_retail_value
                    FROM products p JOIN product_categories c ON c.id=p.category_id
                    WHERE p.active=TRUE
                    GROUP BY c.id,c.name ORDER BY stock_cost_value DESC LIMIT :limit
                    """;
            case "PRODUCT_NO_SALES" -> """
                    SELECT p.product_code,p.part_no,p.name,p.qty AS current_stock,p.selling_price
                    FROM products p
                    WHERE p.active=TRUE AND NOT EXISTS (
                      SELECT 1 FROM sales_products sp JOIN sales s ON s.id=sp.sale_id
                      WHERE s.status='COMPLETED' AND sp.product_code=p.product_code
                        AND (CAST(:fromDate AS date) IS NULL OR s.sale_date>=:fromDate)
                        AND (CAST(:toDate AS date) IS NULL OR s.sale_date<=:toDate)
                    )
                    ORDER BY p.qty DESC,p.name LIMIT :limit
                    """;
            case "INVENTORY_MOVEMENTS" -> """
                    SELECT im.created_at,im.movement_type,im.reference_type,im.reference_id,p.product_code,p.name,
                      im.quantity_change,im.quantity_before,im.quantity_after,im.notes
                    FROM inventory_movements im JOIN products p ON p.id=im.product_id
                    WHERE (:term='%%' OR LOWER(p.name) LIKE :term OR LOWER(p.product_code) LIKE :term)
                      AND (CAST(:fromDate AS date) IS NULL OR im.created_at::date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR im.created_at::date<=:toDate)
                    ORDER BY im.created_at DESC LIMIT :limit
                    """;
            case "PRODUCT_PRICE_HISTORY" -> """
                    SELECT p.product_code,p.part_no,p.name,pph.purchase_price,pph.selling_price,pph.change_source,pph.effective_at
                    FROM product_price_history pph JOIN products p ON p.id=pph.product_id
                    WHERE (:term='%%' OR LOWER(p.name) LIKE :term OR LOWER(p.product_code) LIKE :term OR LOWER(p.part_no) LIKE :term)
                    ORDER BY pph.effective_at DESC LIMIT :limit
                    """;
            case "UNIT_LIST" -> "SELECT unit_code,unit_name,symbol,decimal_allowed,active FROM units WHERE active=TRUE ORDER BY unit_name LIMIT :limit";
            case "PRODUCT_TAX_MAPPINGS" -> """
                    SELECT p.product_code,p.name,ptm.hsn_code,tr.tax_name,tr.gst_rate,ptm.effective_from,ptm.effective_to
                    FROM products p
                    LEFT JOIN product_tax_mapping ptm ON ptm.product_id=p.id AND (ptm.effective_to IS NULL OR ptm.effective_to>=CURRENT_DATE)
                    LEFT JOIN tax_rates tr ON tr.id=ptm.tax_rate_id
                    WHERE p.active=TRUE AND (:term='%%' OR LOWER(p.name) LIKE :term OR LOWER(p.product_code) LIKE :term)
                    ORDER BY p.name LIMIT :limit
                    """;
            case "SALES_SUMMARY" -> """
                    SELECT COUNT(*) AS invoice_count,COALESCE(SUM(grand_total),0) AS sales_total,
                      COALESCE(SUM(discount_amount),0) AS discount_total,COALESCE(SUM(total_tax_amount),0) AS tax_total,
                      COALESCE(SUM(paid_amount),0) AS paid_total,COALESCE(SUM(balance_amount),0) AS receivable_balance
                    FROM sales WHERE status='COMPLETED' AND (CAST(:fromDate AS date) IS NULL OR sale_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR sale_date<=:toDate)
                    """;
            case "SALES_MONTHLY_TREND" -> """
                    SELECT TO_CHAR(DATE_TRUNC('month',sale_date),'YYYY-MM') AS month,
                      COUNT(*) AS invoice_count,COALESCE(SUM(grand_total),0) AS sales_total,
                      COALESCE(AVG(grand_total),0) AS avg_invoice_value
                    FROM sales WHERE status='COMPLETED'
                      AND (CAST(:fromDate AS date) IS NULL OR sale_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR sale_date<=:toDate)
                    GROUP BY DATE_TRUNC('month',sale_date)
                    ORDER BY sales_total DESC,month DESC LIMIT :limit
                    """;
            case "PRODUCT_TOP_REVENUE" -> """
                    SELECT sp.product_code,sp.product_name,SUM(sp.line_total) AS total_revenue,
                      SUM(sp.quantity) AS quantity_sold,COUNT(DISTINCT sp.sale_id) AS invoice_count
                    FROM sales_products sp JOIN sales s ON s.id=sp.sale_id
                    WHERE s.status='COMPLETED' AND (CAST(:fromDate AS date) IS NULL OR s.sale_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR s.sale_date<=:toDate)
                    GROUP BY sp.product_code,sp.product_name ORDER BY total_revenue DESC LIMIT :limit
                    """;
            case "SALES_INVOICE_SEARCH" -> """
                    SELECT s.invoice_number,s.sale_date,s.customer_name,s.customer_phone,s.subtotal,s.discount_amount,
                      s.total_tax_amount,s.grand_total,s.paid_amount,s.balance_amount,s.status,s.payment_status
                    FROM sales s WHERE (:term='%%' OR LOWER(s.invoice_number) LIKE :term OR LOWER(COALESCE(s.customer_name,'')) LIKE :term OR s.customer_phone LIKE :term)
                      AND (CAST(:fromDate AS date) IS NULL OR s.sale_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR s.sale_date<=:toDate)
                    ORDER BY s.sale_date DESC,s.id DESC LIMIT :limit
                    """;
            case "SALES_INVOICE_ITEMS" -> """
                    SELECT s.invoice_number,s.sale_date,sp.product_code,sp.product_name,sp.quantity,sp.unit_price,sp.line_total
                    FROM sales_products sp JOIN sales s ON s.id=sp.sale_id
                    WHERE (:term='%%' OR LOWER(s.invoice_number) LIKE :term OR LOWER(sp.product_code) LIKE :term OR LOWER(sp.product_name) LIKE :term)
                      AND (CAST(:fromDate AS date) IS NULL OR s.sale_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR s.sale_date<=:toDate)
                    ORDER BY s.sale_date DESC,sp.id DESC LIMIT :limit
                    """;
            case "SALES_TOP_PRODUCTS" -> """
                    SELECT sp.product_code,sp.product_name,SUM(sp.quantity) AS quantity_sold,
                      SUM(sp.line_total) AS sales_value,COUNT(DISTINCT sp.sale_id) AS invoice_count
                    FROM sales_products sp JOIN sales s ON s.id=sp.sale_id
                    WHERE s.status='COMPLETED' AND (CAST(:fromDate AS date) IS NULL OR s.sale_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR s.sale_date<=:toDate)
                    GROUP BY sp.product_code,sp.product_name ORDER BY quantity_sold DESC LIMIT :limit
                    """;
            case "SALES_PAYMENT_BREAKDOWN" -> """
                    SELECT sp.payment_method,COUNT(*) AS payment_count,SUM(sp.amount) AS collected_amount
                    FROM sales_payments sp JOIN sales s ON s.id=sp.sale_id
                    WHERE s.status='COMPLETED' AND (CAST(:fromDate AS date) IS NULL OR sp.payment_date::date>=:fromDate)
                      AND (CAST(:toDate AS date) IS NULL OR sp.payment_date::date<=:toDate)
                      AND (CAST(:paymentMethod AS varchar) IS NULL OR sp.payment_method=:paymentMethod)
                    GROUP BY sp.payment_method ORDER BY collected_amount DESC
                    """;
			case "PRODUCTS_MOVEMENTS" -> """
					SELECT
					    p.id AS product_id,
					    p.product_code,
					    p.part_no,
					    p.name AS product_name,
					    p.brand_id,
					    p.category_id,
	
					    COALESCE(SUM(si.quantity), 0) AS total_sold_qty,
	
					    COUNT(DISTINCT s.id) AS total_sales,
	
					    MIN(s.sale_date) AS first_sale_date,
					    MAX(s.sale_date) AS last_sale_date,
	
					    COALESCE(
					        SUM(si.quantity)::NUMERIC /
					        NULLIF((:toDate - :fromDate + 1), 0),
					        0
					    ) AS average_daily_demand
	
					FROM products p
	
					LEFT JOIN sale_items si
					    ON si.product_id = p.id
	
					LEFT JOIN sales s
					    ON s.id = si.sale_id
					    AND s.status = 'COMPLETED'
					    AND s.sale_date >= :fromDate
					    AND s.sale_date < (:toDate + INTERVAL '1 day')
	
					WHERE p.active = TRUE
	
					GROUP BY
					    p.id,
					    p.product_code,
					    p.part_no,
					    p.name,
					    p.brand_id,
					    p.category_id
	
					HAVING COALESCE(SUM(si.quantity), 0) >= :minimumSoldQty
	
					ORDER BY total_sold_qty DESC
					""";
            case "PURCHASE_SUMMARY" -> """
                    SELECT COUNT(*) AS received_purchase_count,COALESCE(SUM(grand_total),0) AS purchase_total,
                      COALESCE(SUM(tax_total),0) AS tax_total,COALESCE(SUM(discount_total),0) AS discount_total
                    FROM purchases WHERE status='RECEIVED' AND (CAST(:fromDate AS date) IS NULL OR purchase_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR purchase_date<=:toDate)
                    """;
            case "PURCHASE_SEARCH" -> """
                    SELECT pu.purchase_number,pu.supplier_invoice_no,pu.purchase_date,su.supplier_name,
                      pu.subtotal,pu.discount_total,pu.tax_total,pu.grand_total,pu.status,pu.received_at
                    FROM purchases pu JOIN suppliers su ON su.id=pu.supplier_id
                    WHERE (:term='%%' OR LOWER(pu.purchase_number) LIKE :term OR LOWER(pu.supplier_invoice_no) LIKE :term OR LOWER(su.supplier_name) LIKE :term)
                      AND (CAST(:fromDate AS date) IS NULL OR pu.purchase_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR pu.purchase_date<=:toDate)
                    ORDER BY pu.purchase_date DESC,pu.id DESC LIMIT :limit
                    """;
            case "PURCHASE_ITEMS" -> """
                    SELECT pu.purchase_number,pu.purchase_date,p.product_code,p.name AS product_name,
                      pi.quantity,pi.purchase_price,pi.discount_amount,pi.tax_amount,pi.line_total
                    FROM purchase_products pi JOIN purchases pu ON pu.id=pi.purchase_id JOIN products p ON p.id=pi.product_id
                    WHERE (:term='%%' OR LOWER(pu.purchase_number) LIKE :term OR LOWER(p.product_code) LIKE :term OR LOWER(p.name) LIKE :term)
                      AND (CAST(:fromDate AS date) IS NULL OR pu.purchase_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR pu.purchase_date<=:toDate)
                    ORDER BY pu.purchase_date DESC,pi.id DESC LIMIT :limit
                    """;
            case "PURCHASE_TOP_PRODUCTS" -> """
                    SELECT p.product_code,p.name AS product_name,SUM(pi.quantity) AS quantity_purchased,
                      SUM(pi.line_total) AS total_purchase_value,COUNT(DISTINCT pi.purchase_id) AS purchase_count
                    FROM purchase_products pi JOIN purchases pu ON pu.id=pi.purchase_id JOIN products p ON p.id=pi.product_id
                    WHERE pu.status='RECEIVED' AND (CAST(:fromDate AS date) IS NULL OR pu.purchase_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR pu.purchase_date<=:toDate)
                    GROUP BY p.id,p.product_code,p.name ORDER BY quantity_purchased DESC LIMIT :limit
                    """;
            case "PURCHASE_PAYMENT_SUMMARY" -> """
                    SELECT pp.payment_method,COUNT(*) AS payment_count,SUM(pp.amount) AS paid_amount
                    FROM purchase_payments pp JOIN purchases pu ON pu.id=pp.purchase_id
                    WHERE pu.status='RECEIVED' AND (CAST(:fromDate AS date) IS NULL OR pp.payment_date::date>=:fromDate)
                      AND (CAST(:toDate AS date) IS NULL OR pp.payment_date::date<=:toDate)
                      AND (CAST(:paymentMethod AS varchar) IS NULL OR pp.payment_method=:paymentMethod)
                    GROUP BY pp.payment_method ORDER BY paid_amount DESC
                    """;
            case "CUSTOMER_LEDGER" -> """
                    SELECT s.sale_date AS transaction_date,s.invoice_number AS reference,'SALE' AS transaction_type,
                      s.grand_total AS debit,s.paid_amount AS credit,s.balance_amount AS balance
                    FROM sales s JOIN customers c ON c.id=s.customer_id
                    WHERE (:term='%%' OR LOWER(c.customer_code) LIKE :term OR LOWER(c.customer_name) LIKE :term)
                      AND s.status='COMPLETED' AND (CAST(:fromDate AS date) IS NULL OR s.sale_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR s.sale_date<=:toDate)
                    ORDER BY s.sale_date DESC LIMIT :limit
                    """;
            case "CUSTOMER_COUNT" -> "SELECT COUNT(*) AS active_customer_count FROM customers WHERE active=TRUE";
            case "CUSTOMER_TOP" -> """
                    SELECT COALESCE(c.customer_code,'WALK-IN') AS customer_code,
                      COALESCE(c.customer_name,s.customer_name,'Walk-in customer') AS customer_name,
                      COUNT(*) AS invoice_count,SUM(s.grand_total) AS total_spent,
                      SUM(s.paid_amount) AS total_paid,SUM(s.balance_amount) AS outstanding_balance
                    FROM sales s LEFT JOIN customers c ON c.id=s.customer_id
                    WHERE s.status='COMPLETED'
                      AND (CAST(:fromDate AS date) IS NULL OR s.sale_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR s.sale_date<=:toDate)
                    GROUP BY c.id,c.customer_code,c.customer_name,COALESCE(c.customer_name,s.customer_name,'Walk-in customer')
                    ORDER BY total_spent DESC LIMIT :limit
                    """;
            case "CUSTOMER_TOP_BY_UNITS" -> """
                    SELECT COALESCE(c.customer_code,'WALK-IN') AS customer_code,
                      COALESCE(c.customer_name,s.customer_name,'Walk-in customer') AS customer_name,
                      SUM(sp.quantity) AS total_units_purchased,SUM(sp.line_total) AS total_sales_value,
                      COUNT(DISTINCT s.id) AS invoice_count
                    FROM sales_products sp JOIN sales s ON s.id=sp.sale_id LEFT JOIN customers c ON c.id=s.customer_id
                    WHERE s.status='COMPLETED'
                      AND (CAST(:fromDate AS date) IS NULL OR s.sale_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR s.sale_date<=:toDate)
                    GROUP BY c.id,c.customer_code,c.customer_name,COALESCE(c.customer_name,s.customer_name,'Walk-in customer')
                    ORDER BY total_units_purchased DESC LIMIT :limit
                    """;
            case "CUSTOMER_SEARCH" -> """
                    SELECT customer_code,customer_name,phone,email,city,state,customer_type,active
                    FROM customers WHERE (:term='%%' OR LOWER(customer_name) LIKE :term OR LOWER(customer_code) LIKE :term OR phone LIKE :term)
                    ORDER BY customer_name LIMIT :limit
                    """;
            case "CUSTOMER_BALANCES" -> """
                    SELECT COALESCE(c.customer_code,'WALK-IN') AS customer_code,
                      COALESCE(c.customer_name,s.customer_name,'Walk-in customer') AS customer_name,
                      COUNT(*) AS invoice_count,SUM(s.grand_total) AS invoiced_total,
                      SUM(s.paid_amount) AS paid_total,SUM(s.balance_amount) AS outstanding_balance
                    FROM sales s LEFT JOIN customers c ON c.id=s.customer_id
                    WHERE s.status='COMPLETED' AND s.balance_amount>0
                      AND (:term='%%' OR LOWER(COALESCE(c.customer_name,s.customer_name,'')) LIKE :term)
                      AND (CAST(:fromDate AS date) IS NULL OR s.sale_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR s.sale_date<=:toDate)
                    GROUP BY c.id,c.customer_code,c.customer_name,
                      COALESCE(c.customer_name,s.customer_name,'Walk-in customer')
                    ORDER BY outstanding_balance DESC LIMIT :limit
                    """;
            case "SUPPLIER_LEDGER" -> """
                    SELECT pu.purchase_date AS transaction_date,pu.purchase_number AS reference,'PURCHASE' AS transaction_type,
                      pu.grand_total AS debit,COALESCE(pay.paid_amount,0) AS credit,
                      GREATEST(pu.grand_total-COALESCE(pay.paid_amount,0),0) AS balance
                    FROM purchases pu JOIN suppliers su ON su.id=pu.supplier_id
                    LEFT JOIN (SELECT purchase_id,SUM(amount) paid_amount FROM purchase_payments GROUP BY purchase_id) pay ON pay.purchase_id=pu.id
                    WHERE (:term='%%' OR LOWER(su.supplier_code) LIKE :term OR LOWER(su.supplier_name) LIKE :term)
                      AND pu.status='RECEIVED' AND (CAST(:fromDate AS date) IS NULL OR pu.purchase_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR pu.purchase_date<=:toDate)
                    ORDER BY pu.purchase_date DESC LIMIT :limit
                    """;
            case "SUPPLIER_COUNT" -> "SELECT COUNT(*) AS active_supplier_count FROM suppliers WHERE active=TRUE";
            case "SUPPLIER_TOP" -> """
                    SELECT su.supplier_code,su.supplier_name,COUNT(*) AS purchase_count,
                      COALESCE(SUM(pu.grand_total),0) AS total_purchased
                    FROM purchases pu JOIN suppliers su ON su.id=pu.supplier_id
                    WHERE pu.status='RECEIVED'
                      AND (CAST(:fromDate AS date) IS NULL OR pu.purchase_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR pu.purchase_date<=:toDate)
                    GROUP BY su.id,su.supplier_code,su.supplier_name
                    ORDER BY total_purchased DESC LIMIT :limit
                    """;
            case "SUPPLIER_BALANCES" -> """
                    SELECT su.supplier_code,su.supplier_name,COUNT(*) AS purchase_count,
                      COALESCE(SUM(pu.grand_total),0) AS purchased_total,
                      COALESCE(SUM(COALESCE(pay.paid_amount,0)),0) AS paid_total,
                      COALESCE(SUM(GREATEST(pu.grand_total-COALESCE(pay.paid_amount,0),0)),0) AS outstanding_balance
                    FROM purchases pu JOIN suppliers su ON su.id=pu.supplier_id
                    LEFT JOIN (SELECT purchase_id,SUM(amount) paid_amount FROM purchase_payments GROUP BY purchase_id) pay ON pay.purchase_id=pu.id
                    WHERE pu.status='RECEIVED'
                      AND (:term='%%' OR LOWER(su.supplier_name) LIKE :term OR LOWER(su.supplier_code) LIKE :term)
                      AND (CAST(:fromDate AS date) IS NULL OR pu.purchase_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR pu.purchase_date<=:toDate)
                    GROUP BY su.id,su.supplier_code,su.supplier_name
                    HAVING COALESCE(SUM(GREATEST(pu.grand_total-COALESCE(pay.paid_amount,0),0)),0)>0
                    ORDER BY outstanding_balance DESC LIMIT :limit
                    """;
            case "SUPPLIER_SEARCH" -> """
                    SELECT supplier_code,supplier_name,contact_person,phone,email,city,state,supplier_type,active
                    FROM suppliers WHERE (:term='%%' OR LOWER(supplier_name) LIKE :term OR LOWER(supplier_code) LIKE :term OR phone LIKE :term)
                    ORDER BY supplier_name LIMIT :limit
                    """;
            case "SALES_LEDGER" -> """
                    SELECT sale_date AS transaction_date,invoice_number AS reference,'SALES' AS transaction_type,
                      grand_total AS debit,paid_amount AS credit,balance_amount AS balance
                    FROM sales WHERE status='COMPLETED' AND (CAST(:fromDate AS date) IS NULL OR sale_date>=:fromDate)
                      AND (CAST(:toDate AS date) IS NULL OR sale_date<=:toDate) AND (:term='%%' OR LOWER(invoice_number) LIKE :term)
                    ORDER BY sale_date DESC LIMIT :limit
                    """;
            case "PURCHASE_LEDGER" -> """
                    SELECT pu.purchase_date AS transaction_date,pu.purchase_number AS reference,'PURCHASE' AS transaction_type,
                      pu.grand_total AS debit,COALESCE(pay.paid_amount,0) AS credit,
                      GREATEST(pu.grand_total-COALESCE(pay.paid_amount,0),0) AS balance
                    FROM purchases pu LEFT JOIN (SELECT purchase_id,SUM(amount) paid_amount FROM purchase_payments GROUP BY purchase_id) pay ON pay.purchase_id=pu.id
                    WHERE pu.status='RECEIVED' AND (CAST(:fromDate AS date) IS NULL OR pu.purchase_date>=:fromDate)
                      AND (CAST(:toDate AS date) IS NULL OR pu.purchase_date<=:toDate) AND (:term='%%' OR LOWER(pu.purchase_number) LIKE :term)
                    ORDER BY pu.purchase_date DESC LIMIT :limit
                    """;
            case "EXPENSE_CATEGORY_LIST" -> "SELECT name,description,active FROM expense_categories WHERE active=TRUE AND (:term='%%' OR LOWER(name) LIKE :term) ORDER BY name LIMIT :limit";
            case "EXPENSE_SUMMARY" -> """
                    SELECT COUNT(*) AS expense_count,COALESCE(SUM(amount),0) AS expense_total
                    FROM expenses WHERE status='ACTIVE' AND (CAST(:fromDate AS date) IS NULL OR expense_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR expense_date<=:toDate)
                    """;
            case "EXPENSE_DETAILS" -> """
                    SELECT e.expense_date,ec.name AS category,e.title,e.amount,e.payment_method,e.reference_number,e.status
                    FROM expenses e JOIN expense_categories ec ON ec.id=e.category_id
                    WHERE (:term='%%' OR LOWER(ec.name) LIKE :term OR LOWER(e.title) LIKE :term)
                      AND (CAST(:fromDate AS date) IS NULL OR e.expense_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR e.expense_date<=:toDate)
                    ORDER BY e.expense_date DESC,e.id DESC LIMIT :limit
                    """;
            case "EXPENSE_BY_CATEGORY" -> """
                    SELECT ec.name AS category,COUNT(*) AS expense_count,COALESCE(SUM(e.amount),0) AS total_amount
                    FROM expenses e JOIN expense_categories ec ON ec.id=e.category_id
                    WHERE e.status='ACTIVE'
                      AND (CAST(:fromDate AS date) IS NULL OR e.expense_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR e.expense_date<=:toDate)
                    GROUP BY ec.name ORDER BY total_amount DESC LIMIT :limit
                    """;
            case "SALES_RETURN_SUMMARY" -> """
                    SELECT COUNT(*) AS return_count,COALESCE(SUM(total_return_amount),0) AS returned_amount
                    FROM sales_returns WHERE (CAST(:fromDate AS date) IS NULL OR return_date::date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR return_date::date<=:toDate)
                    """;
            case "SALES_REFUND_SUMMARY" -> """
                    SELECT COUNT(*) AS refund_count,COALESCE(SUM(amount),0) AS refunded_amount
                    FROM sales_refunds WHERE (CAST(:fromDate AS date) IS NULL OR refund_date::date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR refund_date::date<=:toDate)
                    """;
            case "SALES_CANCELLATION_SUMMARY" -> """
                    SELECT invoice_number,cancellation_reason,cancelled_at,original_grand_total,
                      cancelled_invoice_amount,refund_amount,refund_method,refund_status,receivable_adjustment_amount
                    FROM sales_invoice_cancellations
                    WHERE (:term='%%' OR LOWER(invoice_number) LIKE :term OR LOWER(cancellation_reason) LIKE :term)
                      AND (CAST(:fromDate AS date) IS NULL OR cancelled_at::date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR cancelled_at::date<=:toDate)
                    ORDER BY cancelled_at DESC LIMIT :limit
                    """;
            case "PURCHASE_RETURN_SUMMARY" -> """
                    SELECT COUNT(*) AS return_count,COALESCE(SUM(total_return_amount),0) AS purchase_return_amount
                    FROM purchase_returns WHERE (CAST(:fromDate AS date) IS NULL OR return_date::date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR return_date::date<=:toDate)
                    """;
            case "SUPPLIER_CREDIT_SUMMARY" -> """
                    WITH applied AS (SELECT supplier_credit_id,SUM(amount) AS applied_amount FROM supplier_credit_applications GROUP BY supplier_credit_id),
                    refunded AS (SELECT supplier_credit_id,SUM(amount) AS refunded_amount FROM supplier_refunds GROUP BY supplier_credit_id)
                    SELECT COUNT(*) AS credit_count,COALESCE(SUM(sc.amount),0) AS credit_total,
                      COALESCE(SUM(a.applied_amount),0) AS applied_total,COALESCE(SUM(r.refunded_amount),0) AS refunded_total
                    FROM supplier_credits sc LEFT JOIN applied a ON a.supplier_credit_id=sc.id
                    LEFT JOIN refunded r ON r.supplier_credit_id=sc.id
                    WHERE (CAST(:fromDate AS date) IS NULL OR sc.credit_date::date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR sc.credit_date::date<=:toDate)
                    """;
            case "CASH_SESSION_STATUS" -> """
                    SELECT cr.name AS register_name,crs.status,crs.opened_at,crs.opening_balance,crs.closed_at,
                      crs.expected_closing_balance,crs.actual_closing_balance,crs.difference
                    FROM cash_register_sessions crs JOIN cash_registers cr ON cr.id=crs.cash_register_id
                    WHERE (CAST(:fromDate AS date) IS NULL OR crs.opened_at::date>=:fromDate)
                      AND (CAST(:toDate AS date) IS NULL OR crs.opened_at::date<=:toDate)
                    ORDER BY crs.opened_at DESC LIMIT :limit
                    """;
            case "CASH_SESSION_SUMMARY" -> """
                    SELECT COUNT(*) AS session_count,COUNT(*) FILTER(WHERE status='OPEN') AS open_sessions,
                      COUNT(*) FILTER(WHERE status='CLOSED') AS closed_sessions,
                      COALESCE(SUM(difference) FILTER(WHERE status='CLOSED'),0) AS net_cash_difference
                    FROM cash_register_sessions WHERE (CAST(:fromDate AS date) IS NULL OR opened_at::date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR opened_at::date<=:toDate)
                    """;
            case "CASH_MOVEMENTS" -> """
                    SELECT cr.name AS register_name,crm.movement_type,crm.source_type,crm.amount,crm.description,crm.created_at
                    FROM cash_register_movements crm
                    JOIN cash_register_sessions crs ON crs.id=crm.session_id
                    JOIN cash_registers cr ON cr.id=crs.cash_register_id
                    WHERE (CAST(:fromDate AS date) IS NULL OR crm.created_at::date>=:fromDate)
                      AND (CAST(:toDate AS date) IS NULL OR crm.created_at::date<=:toDate)
                    ORDER BY crm.created_at DESC LIMIT :limit
                    """;
            case "DAILY_CLOSING_SUMMARY" -> """
                    SELECT business_date,sales_count,sales_total,sales_paid_total,sales_balance_total,purchase_count,purchase_total,
                      expense_count,expense_total,cash_expected_total,cash_actual_total,cash_difference_total,closed_at
                    FROM daily_closings WHERE (CAST(:fromDate AS date) IS NULL OR business_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR business_date<=:toDate)
                    ORDER BY business_date DESC LIMIT :limit
                    """;
            case "TAX_RATE_LIST" -> """
                    SELECT tax_name,gst_rate,cgst_rate,sgst_rate,igst_rate,effective_from,effective_to,active
                    FROM tax_rates WHERE active=TRUE AND (effective_to IS NULL OR effective_to>=CURRENT_DATE)
                    ORDER BY gst_rate,effective_from DESC LIMIT :limit
                    """;
            case "USER_LIST" -> """
                    SELECT u.username,u.enabled,COALESCE(STRING_AGG(r.name, ', ' ORDER BY r.name),'NONE') AS roles
                    FROM users u LEFT JOIN user_roles ur ON ur.user_id=u.id LEFT JOIN roles r ON r.id=ur.role_id
                    GROUP BY u.id,u.username,u.enabled ORDER BY u.username LIMIT :limit
                    """;
            case "ROLE_LIST" -> "SELECT name,description,created_at FROM roles ORDER BY name LIMIT :limit";
            case "PERMISSION_LIST" -> "SELECT module,code,name,description,action,enabled FROM permissions WHERE enabled=TRUE AND (:term='%%' OR LOWER(module) LIKE :term OR LOWER(code) LIKE :term OR LOWER(name) LIKE :term) ORDER BY module,action LIMIT :limit";
            case "SETTINGS_SUMMARY" -> """
                    SELECT jsonb_build_object(
                      'business_profile',(SELECT to_jsonb(x) FROM (SELECT business_name,legal_name,gstin,pan,registered_address,shop_address,city,state,state_code,pincode,phone,email,currency,time_zone FROM business_profile_settings ORDER BY id DESC LIMIT 1) x),
                      'invoice_document',(SELECT to_jsonb(x) FROM (SELECT invoice_prefix,number_padding,fy_reset_policy,print_page_size,copy_count,show_gst_breakdown,show_hsn_sac,terms_and_conditions,footer_text FROM invoice_document_settings ORDER BY id DESC LIMIT 1) x),
                      'financial_year',(SELECT to_jsonb(x) FROM (SELECT fy_label,start_date,end_date,period_lock_date,prevent_locked_period_edits,is_current FROM financial_year_settings WHERE is_current=TRUE ORDER BY id DESC LIMIT 1) x)
                    ) AS settings_summary
                    """;
            case "REPORTS_OVERVIEW" -> """
                    SELECT (SELECT COUNT(*) FROM sales WHERE status='COMPLETED' AND sale_date=CURRENT_DATE) AS today_invoice_count,
                      (SELECT COALESCE(SUM(grand_total),0) FROM sales WHERE status='COMPLETED' AND sale_date=CURRENT_DATE) AS today_sales,
                      (SELECT COUNT(*) FROM purchases WHERE status='RECEIVED' AND purchase_date=CURRENT_DATE) AS today_purchase_count,
                      (SELECT COALESCE(SUM(grand_total),0) FROM purchases WHERE status='RECEIVED' AND purchase_date=CURRENT_DATE) AS today_purchase_total,
                      (SELECT COUNT(*) FROM products WHERE active=TRUE) AS active_products,
                      (SELECT COUNT(*) FROM products WHERE active=TRUE AND GREATEST(qty-quarantine_qty-scrap_qty,0)<=minimum_stock) AS low_stock_products,
                      (SELECT COALESCE(SUM(amount),0) FROM expenses WHERE status='ACTIVE' AND expense_date=CURRENT_DATE) AS today_expenses
                    """;
            case "AUDIT_SEARCH" -> """
                    SELECT created_at,username,action,entity_type,entity_id,description FROM audit_logs
                    WHERE (:term='%%' OR LOWER(username) LIKE :term OR LOWER(entity_type) LIKE :term OR LOWER(entity_id) LIKE :term OR LOWER(description) LIKE :term)
                      AND (CAST(:fromDate AS date) IS NULL OR created_at::date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR created_at::date<=:toDate)
                    ORDER BY created_at DESC LIMIT :limit
                    """;
            default -> throw new IllegalArgumentException("Unsupported ERP tool: " + toolName);
        };
    }

    private static final Map<String, Set<String>> APPROVED_SCHEMA = Map.ofEntries(
            Map.entry("customers", Set.of("id", "customer_code", "customer_name", "phone", "city", "state", "active")),
            Map.entry("suppliers", Set.of("id", "supplier_code", "supplier_name", "phone", "city", "state", "active")),
            Map.entry("products", Set.of("id", "product_code", "part_no", "name", "qty", "minimum_stock", "selling_price", "purchase_price", "brand_id", "category_id", "active")),
            Map.entry("product_brands", Set.of("id", "name", "active")),
            Map.entry("product_categories", Set.of("id", "name", "active")),
            Map.entry("sales", Set.of("id", "invoice_number", "sale_date", "customer_id", "customer_name", "grand_total", "paid_amount", "balance_amount", "status")),
            Map.entry("sales_products", Set.of("id", "sale_id", "product_code", "product_name", "quantity", "line_total")),
            Map.entry("purchases", Set.of("id", "purchase_number", "purchase_date", "supplier_id", "grand_total", "status")),
            Map.entry("purchase_products", Set.of("id", "purchase_id", "product_id", "quantity", "line_total")),
            Map.entry("expenses", Set.of("id", "category_id", "expense_date", "title", "amount", "payment_method", "status")),
            Map.entry("expense_categories", Set.of("id", "name", "active"))
    );

    private static final Map<String, String> TABLE_PERMISSIONS = Map.ofEntries(
            Map.entry("customers", "CUSTOMERS.VIEW"),
            Map.entry("suppliers", "SUPPLIERS.VIEW"),
            Map.entry("products", "PRODUCTS.VIEW"),
            Map.entry("product_brands", "BRANDS.VIEW"),
            Map.entry("product_categories", "CATEGORIES.VIEW"),
            Map.entry("sales", "SALES.VIEW"),
            Map.entry("sales_products", "SALES.VIEW"),
            Map.entry("purchases", "PURCHASES.VIEW"),
            Map.entry("purchase_products", "PURCHASES.VIEW"),
            Map.entry("expenses", "EXPENSES.VIEW"),
            Map.entry("expense_categories", "EXPENSES.VIEW")
    );

    private static final Set<String> APPROVED_JOINS = Set.of(
            "sales->customers:customer_id=id",
            "sales_products->sales:sale_id=id",
            "purchases->suppliers:supplier_id=id",
            "purchase_products->purchases:purchase_id=id",
            "purchase_products->products:product_id=id",
            "products->product_brands:brand_id=id",
            "products->product_categories:category_id=id",
            "expenses->expense_categories:category_id=id"
    );

    private static final Pattern NON_SELECT_SQL = Pattern.compile(
            "(?i)\\b(insert|update|delete|drop|alter|truncate|create|grant|revoke|execute)\\b"
    );

    public String compileSafeDynamicQuery(DynamicQuerySpec spec, AiSecurityService.AiUser user) {
        if (spec == null || spec.table() == null || !APPROVED_SCHEMA.containsKey(spec.table())) {
            throw new IllegalArgumentException("Unknown or unapproved ERP table.");
        }
        security.requirePermission(user.subject(), TABLE_PERMISSIONS.get(spec.table()));
        Set<String> baseCols = APPROVED_SCHEMA.get(spec.table());
        if (spec.columns() == null || spec.columns().isEmpty()) {
            throw new IllegalArgumentException("At least one column must be selected.");
        }
        for (String col : spec.columns()) {
            if (col == null || NON_SELECT_SQL.matcher(col).find()) {
                throw new IllegalArgumentException("Invalid or unsafe SQL expression.");
            }
            if (!baseCols.contains(col) && (spec.joinTable() == null
                    || !APPROVED_SCHEMA.getOrDefault(spec.joinTable(), Set.of()).contains(col))) {
                throw new IllegalArgumentException("Unknown or unauthorized column: " + col);
            }
        }
        if (spec.joinTable() != null && !spec.joinTable().isBlank()) {
            if (!APPROVED_SCHEMA.containsKey(spec.joinTable())) {
                throw new IllegalArgumentException("Unknown join table.");
            }
            security.requirePermission(user.subject(), TABLE_PERMISSIONS.get(spec.joinTable()));
            String joinKey = spec.table() + "->" + spec.joinTable() + ":" + spec.joinLeftCol() + "=" + spec.joinRightCol();
            if (!APPROVED_JOINS.contains(joinKey)) {
                throw new IllegalArgumentException("Invalid join relationship: " + joinKey);
            }
        }
        int safeLimit = Math.max(1, Math.min(spec.limit() <= 0 ? 20 : spec.limit(), 100));
        String cols = String.join(", ", spec.columns());
        StringBuilder sql = new StringBuilder("SELECT ").append(cols).append(" FROM ").append(spec.table());
        if (spec.joinTable() != null && !spec.joinTable().isBlank()) {
            sql.append(" JOIN ").append(spec.joinTable())
                    .append(" ON ").append(spec.table()).append('.').append(spec.joinLeftCol())
                    .append(" = ").append(spec.joinTable()).append('.').append(spec.joinRightCol());
        }
        sql.append(" LIMIT ").append(safeLimit);
        return sql.toString();
    }

    public record DynamicQuerySpec(
            String table,
            List<String> columns,
            String joinTable,
            String joinLeftCol,
            String joinRightCol,
            int limit
    ) {
    }

    public record ToolInvocation(
            String toolName,
            String searchTerm,
            LocalDate dateFrom,
            LocalDate dateTo,
            String paymentMethod,
            int limit
    ) {
    }

    public record ToolResult(
            String toolName,
            String domain,
            String description,
            List<Map<String, Object>> rows
    ) {
    }
}
