package com.autoparts.erp.ai.business;

import com.autoparts.erp.ai.security.AiUserContext;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import java.util.*;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
public class ErpBusinessToolService {
 private static final Logger log = LoggerFactory.getLogger(ErpBusinessToolService.class);
 /**
  * Business-data queries must use the dedicated SELECT-only AI datasource.
  */
 private final NamedParameterJdbcTemplate jdbc;

 /**
  * Permission checks use the primary application datasource because the
  * AI reader intentionally has no access to authorization tables.
  */
 private final NamedParameterJdbcTemplate authorizationJdbc;
 private static final Map<BusinessOperation,String> PERMISSIONS=Map.ofEntries(
  Map.entry(BusinessOperation.PRODUCT_SEARCH,"PRODUCTS.VIEW"),Map.entry(BusinessOperation.STOCK_LOOKUP,"INVENTORY.VIEW"),Map.entry(BusinessOperation.PRODUCT_COUNT,"PRODUCTS.VIEW"),
  Map.entry(BusinessOperation.CATEGORY_LIST,"CATEGORIES.VIEW"),Map.entry(BusinessOperation.BRAND_LIST,"BRANDS.VIEW"),
  Map.entry(BusinessOperation.LOW_STOCK,"INVENTORY.VIEW"),Map.entry(BusinessOperation.STOCK_VALUATION,"INVENTORY.VIEW"),
  Map.entry(BusinessOperation.INVENTORY_MOVEMENTS,"INVENTORY.VIEW"),
  Map.entry(BusinessOperation.SALES_SUMMARY,"SALES.VIEW"),Map.entry(BusinessOperation.SALES_INVOICE_SEARCH,"SALES.VIEW"),
  Map.entry(BusinessOperation.SALES_TOP_PRODUCTS,"SALES.VIEW"),
  Map.entry(BusinessOperation.SALES_PAYMENT_BREAKDOWN,"SALES.VIEW"),
  Map.entry(BusinessOperation.PURCHASE_SUMMARY,"PURCHASES.VIEW"),Map.entry(BusinessOperation.PURCHASE_SEARCH,"PURCHASES.VIEW"),
  Map.entry(BusinessOperation.PURCHASE_PAYMENT_SUMMARY,"PURCHASES.PAYMENT_VIEW"),
  Map.entry(BusinessOperation.CUSTOMER_SEARCH,"CUSTOMERS.VIEW"),Map.entry(BusinessOperation.CUSTOMER_COUNT,"CUSTOMERS.VIEW"),
  Map.entry(BusinessOperation.CUSTOMER_BALANCES,"CUSTOMERS.LEDGER_VIEW"),Map.entry(BusinessOperation.CUSTOMER_LEDGER,"CUSTOMERS.LEDGER_VIEW"),
  Map.entry(BusinessOperation.SUPPLIER_SEARCH,"SUPPLIERS.VIEW"),Map.entry(BusinessOperation.SUPPLIER_COUNT,"SUPPLIERS.VIEW"),Map.entry(BusinessOperation.SUPPLIER_LEDGER,"SUPPLIERS.LEDGER_VIEW"),Map.entry(BusinessOperation.EXPENSE_SUMMARY,"EXPENSES.VIEW"),Map.entry(BusinessOperation.EXPENSE_CATEGORY_LIST,"EXPENSE_CATEGORIES.VIEW"),Map.entry(BusinessOperation.SALES_LEDGER,"SALES.LEDGER_VIEW"),Map.entry(BusinessOperation.PURCHASE_LEDGER,"PURCHASES.LEDGER_VIEW"),
  Map.entry(BusinessOperation.SALES_RETURN_SUMMARY,"SALES_RETURNS.VIEW"),Map.entry(BusinessOperation.SALES_REFUND_SUMMARY,"SALES_RETURNS.VIEW"),
  Map.entry(BusinessOperation.SALES_CANCELLATION_SUMMARY,"SALES.VIEW"),
  Map.entry(BusinessOperation.PURCHASE_RETURN_SUMMARY,"PURCHASE_RETURNS.VIEW"),Map.entry(BusinessOperation.SUPPLIER_CREDIT_SUMMARY,"SUPPLIERS.LEDGER_VIEW"),
  Map.entry(BusinessOperation.CASH_SESSION_STATUS,"CASH_REGISTER.VIEW"),Map.entry(BusinessOperation.CASH_SESSION_SUMMARY,"CASH_REGISTER.VIEW"),
  Map.entry(BusinessOperation.DAILY_CLOSING_SUMMARY,"DAILY_CLOSING.VIEW"),Map.entry(BusinessOperation.TAX_RATE_LIST,"TAX_RATES.VIEW"),
  Map.entry(BusinessOperation.AUDIT_SEARCH,"AUDIT_LOGS.VIEW"),Map.entry(BusinessOperation.ROLE_LIST,"ROLES.VIEW"),Map.entry(BusinessOperation.PERMISSION_LIST,"PERMISSIONS.VIEW"),Map.entry(BusinessOperation.SETTINGS_SUMMARY,"SETTINGS.BUSINESS_PROFILE.VIEW"),Map.entry(BusinessOperation.REPORTS_OVERVIEW,"REPORTS.VIEW")
 );
 public ErpBusinessToolService(
         @Qualifier("aiToolNamedParameterJdbcTemplate") NamedParameterJdbcTemplate jdbc,
         @Qualifier("namedParameterJdbcTemplate") NamedParameterJdbcTemplate authorizationJdbc) {
  this.jdbc = Objects.requireNonNull(jdbc, "AI read-only JDBC template is required");
  this.authorizationJdbc = Objects.requireNonNull(
          authorizationJdbc, "Primary authorization JDBC template is required");
  EnumSet<BusinessOperation> unmapped = EnumSet.allOf(BusinessOperation.class);
  unmapped.removeAll(PERMISSIONS.keySet());
  unmapped.remove(BusinessOperation.UNSUPPORTED);
  if (!unmapped.isEmpty()) {
   throw new IllegalStateException("ERP operations are missing permission mappings: " + unmapped);
  }
 }

 public BusinessToolResult execute(BusinessQueryPlan plan, AiUserContext user) {
  Objects.requireNonNull(plan, "query plan is required");
  Objects.requireNonNull(user, "authenticated AI user context is required");
  if (plan.operation() == BusinessOperation.UNSUPPORTED) {
   throw new IllegalArgumentException("Unsupported ERP query cannot be executed");
  }
  if (user.subject() == null || user.subject().isBlank()) {
   throw new AccessDeniedException("An authenticated ERP user is required.");
  }

  String required=PERMISSIONS.get(plan.operation());
  if(required==null) throw new AccessDeniedException("This ERP query is not registered.");
  assertPermission(user.subject(),required);
  if (plan.operation() == BusinessOperation.SETTINGS_SUMMARY) {
   assertPermission(user.subject(), "SETTINGS.INVOICE.VIEW");
   assertPermission(user.subject(), "SETTINGS.FINANCIAL_YEAR.VIEW");
  }
  MapSqlParameterSource p=new MapSqlParameterSource()
   .addValue("term", plan.searchTerm().isBlank()
       ? "%%"
       : "%" + plan.searchTerm().toLowerCase(Locale.ROOT) + "%")
   .addValue("rawTerm", plan.searchTerm())
   .addValue("fromDate",plan.dateFrom()).addValue("toDate",plan.dateTo())
   .addValue("paymentMethod",plan.paymentMethod().isBlank()?null:plan.paymentMethod())
   .addValue("limit",plan.limit());
  try {
   List<Map<String, Object>> rows = run(plan.operation(), p);
   return new BusinessToolResult(
       plan.operation(),
       description(plan.operation()),
       rows
   );
  } catch (org.springframework.dao.DataAccessException exception) {
   log.error("ERP AI read operation failed. operation={}, subject={}",
       plan.operation(), user.subject(), exception);
   throw new IllegalStateException(
       "The requested ERP information is temporarily unavailable.", exception);
  }
 }
 private void assertPermission(String username,String permission){
  String sql="""
   WITH active_roles AS (
     SELECT r.id,r.name FROM users u
     JOIN user_roles ur ON ur.user_id=u.id
     JOIN roles r ON r.id=ur.role_id
     WHERE LOWER(u.username)=LOWER(:username) AND u.enabled=TRUE
   ), admin_role AS (
     SELECT COALESCE(BOOL_OR(name='ADMIN'),FALSE) AS is_admin FROM active_roles
   )
   SELECT p.code FROM permissions p CROSS JOIN admin_role a
   WHERE p.code=:permission AND p.enabled=TRUE
     AND (a.is_admin OR EXISTS (
       SELECT 1 FROM role_permissions rp JOIN active_roles ar ON ar.id=rp.role_id
       WHERE rp.permission_id=p.id
     ))
   """;
  MapSqlParameterSource params=new MapSqlParameterSource().addValue("username",username).addValue("permission",permission);
  if(authorizationJdbc.queryForList(sql,params).isEmpty())
   throw new AccessDeniedException("You are not authorized to view this ERP information.");
 }
 private List<Map<String,Object>> run(BusinessOperation op,MapSqlParameterSource p){
  String sql=switch(op){
   case STOCK_LOOKUP -> """
    SELECT product_code,part_no,name,brand_id,category_id,qty,minimum_stock,quarantine_qty,scrap_qty,
      GREATEST(qty-quarantine_qty-scrap_qty,0) AS available_qty,unit,selling_price,purchase_price
    FROM products
    WHERE active=TRUE AND (LOWER(product_code)=LOWER(:rawTerm) OR LOWER(part_no)=LOWER(:rawTerm))
    ORDER BY name LIMIT 1
    """;
   case PRODUCT_SEARCH -> """
    SELECT p.product_code,p.part_no,p.name,b.name AS brand,c.name AS category,p.selling_price,p.purchase_price,p.unit
    FROM products p JOIN product_brands b ON b.id=p.brand_id JOIN product_categories c ON c.id=p.category_id
    WHERE p.active=TRUE AND (:term='%%' OR LOWER(p.name) LIKE :term OR LOWER(p.product_code) LIKE :term OR LOWER(p.part_no) LIKE :term)
    ORDER BY p.name LIMIT :limit
    """;
   case PRODUCT_COUNT -> "SELECT COUNT(*) AS active_product_count FROM products WHERE active=TRUE";
   case CATEGORY_LIST -> "SELECT name,description,active FROM product_categories WHERE active=TRUE AND (:term='%%' OR LOWER(name) LIKE :term) ORDER BY name LIMIT :limit";
   case BRAND_LIST -> "SELECT name,description,active FROM product_brands WHERE active=TRUE AND (:term='%%' OR LOWER(name) LIKE :term) ORDER BY name LIMIT :limit";
   case LOW_STOCK -> """
    SELECT product_code,part_no,name,qty,minimum_stock,quarantine_qty,scrap_qty,
      GREATEST(qty-quarantine_qty-scrap_qty,0) AS available_qty,unit
    FROM products WHERE active=TRUE AND GREATEST(qty-quarantine_qty-scrap_qty,0)<=minimum_stock
    ORDER BY available_qty,name LIMIT :limit
    """;
   case STOCK_VALUATION -> """
    SELECT COUNT(*) AS active_products,COALESCE(SUM(qty*purchase_price),0) AS gross_cost_value,
      COALESCE(SUM(GREATEST(qty-quarantine_qty-scrap_qty,0)*purchase_price),0) AS available_stock_cost_value,
      COALESCE(SUM(GREATEST(qty-quarantine_qty-scrap_qty,0)*selling_price),0) AS available_stock_retail_value
    FROM products WHERE active=TRUE
    """;
   case INVENTORY_MOVEMENTS -> """
    SELECT im.created_at,im.movement_type,im.reference_type,im.reference_id,p.product_code,p.name,
      im.quantity_change,im.quantity_before,im.quantity_after,im.notes
    FROM inventory_movements im JOIN products p ON p.id=im.product_id
    WHERE (:term='%%' OR LOWER(p.name) LIKE :term OR LOWER(p.product_code) LIKE :term)
      AND (CAST(:fromDate AS date) IS NULL OR im.created_at::date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR im.created_at::date<=:toDate)
    ORDER BY im.created_at DESC LIMIT :limit
    """;
   case SALES_SUMMARY -> """
    SELECT COUNT(*) AS invoice_count,COALESCE(SUM(grand_total),0) AS sales_total,
      COALESCE(SUM(discount_amount),0) AS discount_total,COALESCE(SUM(total_tax_amount),0) AS tax_total,
      COALESCE(SUM(paid_amount),0) AS paid_total,COALESCE(SUM(balance_amount),0) AS receivable_balance
    FROM sales WHERE status='COMPLETED' AND (CAST(:fromDate AS date) IS NULL OR sale_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR sale_date<=:toDate)
    """;
   case SALES_INVOICE_SEARCH -> """
    SELECT s.invoice_number,s.sale_date,s.customer_name,s.customer_phone,s.subtotal,s.discount_amount,
      s.total_tax_amount,s.grand_total,s.paid_amount,s.balance_amount,s.status,s.payment_status
    FROM sales s WHERE (:term='%%' OR LOWER(s.invoice_number) LIKE :term OR LOWER(COALESCE(s.customer_name,'')) LIKE :term OR s.customer_phone LIKE :term)
      AND (CAST(:fromDate AS date) IS NULL OR s.sale_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR s.sale_date<=:toDate)
    ORDER BY s.sale_date DESC,s.id DESC LIMIT :limit
    """;
   case SALES_TOP_PRODUCTS -> """
    SELECT sp.product_code,sp.product_name,SUM(sp.quantity) AS quantity_sold,
      SUM(sp.line_total) AS sales_value,COUNT(DISTINCT sp.sale_id) AS invoice_count
    FROM sales_products sp JOIN sales s ON s.id=sp.sale_id
    WHERE s.status='COMPLETED' AND (CAST(:fromDate AS date) IS NULL OR s.sale_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR s.sale_date<=:toDate)
    GROUP BY sp.product_code,sp.product_name ORDER BY quantity_sold DESC LIMIT :limit
    """;
   case SALES_PAYMENT_BREAKDOWN -> """
    SELECT sp.payment_method,COUNT(*) AS payment_count,SUM(sp.amount) AS collected_amount
    FROM sales_payments sp JOIN sales s ON s.id=sp.sale_id
    WHERE s.status='COMPLETED' AND (CAST(:fromDate AS date) IS NULL OR sp.payment_date::date>=:fromDate)
      AND (CAST(:toDate AS date) IS NULL OR sp.payment_date::date<=:toDate)
      AND (CAST(:paymentMethod AS varchar) IS NULL OR sp.payment_method=:paymentMethod)
    GROUP BY sp.payment_method ORDER BY collected_amount DESC
    """;
   case PURCHASE_SUMMARY -> """
    SELECT COUNT(*) AS received_purchase_count,COALESCE(SUM(grand_total),0) AS purchase_total,
      COALESCE(SUM(tax_total),0) AS tax_total,COALESCE(SUM(discount_total),0) AS discount_total
    FROM purchases WHERE status='RECEIVED' AND (CAST(:fromDate AS date) IS NULL OR purchase_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR purchase_date<=:toDate)
    """;
   case PURCHASE_SEARCH -> """
    SELECT pu.purchase_number,pu.supplier_invoice_no,pu.purchase_date,su.supplier_name,
      pu.subtotal,pu.discount_total,pu.tax_total,pu.grand_total,pu.status,pu.received_at
    FROM purchases pu JOIN suppliers su ON su.id=pu.supplier_id
    WHERE (:term='%%' OR LOWER(pu.purchase_number) LIKE :term OR LOWER(pu.supplier_invoice_no) LIKE :term OR LOWER(su.supplier_name) LIKE :term)
      AND (CAST(:fromDate AS date) IS NULL OR pu.purchase_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR pu.purchase_date<=:toDate)
    ORDER BY pu.purchase_date DESC,pu.id DESC LIMIT :limit
    """;
   case PURCHASE_PAYMENT_SUMMARY -> """
    SELECT pp.payment_method,COUNT(*) AS payment_count,SUM(pp.amount) AS paid_amount
    FROM purchase_payments pp JOIN purchases pu ON pu.id=pp.purchase_id
    WHERE pu.status='RECEIVED' AND (CAST(:fromDate AS date) IS NULL OR pp.payment_date::date>=:fromDate)
      AND (CAST(:toDate AS date) IS NULL OR pp.payment_date::date<=:toDate)
      AND (CAST(:paymentMethod AS varchar) IS NULL OR pp.payment_method=:paymentMethod)
    GROUP BY pp.payment_method ORDER BY paid_amount DESC
    """;
   case CUSTOMER_LEDGER -> """
    SELECT s.sale_date AS transaction_date,s.invoice_number AS reference,'SALE' AS transaction_type,
      s.grand_total AS debit,s.paid_amount AS credit,s.balance_amount AS balance
    FROM sales s JOIN customers c ON c.id=s.customer_id
    WHERE (:term='%%' OR LOWER(c.customer_code) LIKE :term OR LOWER(c.customer_name) LIKE :term)
      AND s.status='COMPLETED' AND (CAST(:fromDate AS date) IS NULL OR s.sale_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR s.sale_date<=:toDate)
    ORDER BY s.sale_date DESC LIMIT :limit
    """;
   case CUSTOMER_COUNT -> "SELECT COUNT(*) AS active_customer_count FROM customers WHERE active=TRUE";
   case CUSTOMER_SEARCH -> """
    SELECT customer_code,customer_name,phone,email,city,state,customer_type,active
    FROM customers WHERE (:term='%%' OR LOWER(customer_name) LIKE :term OR LOWER(customer_code) LIKE :term OR phone LIKE :term)
    ORDER BY customer_name LIMIT :limit
    """;
   case CUSTOMER_BALANCES -> """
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
   case SUPPLIER_LEDGER -> """
    SELECT pu.purchase_date AS transaction_date,pu.purchase_number AS reference,'PURCHASE' AS transaction_type,
      pu.grand_total AS debit,COALESCE(pay.paid_amount,0) AS credit,
      GREATEST(pu.grand_total-COALESCE(pay.paid_amount,0),0) AS balance
    FROM purchases pu JOIN suppliers su ON su.id=pu.supplier_id
    LEFT JOIN (SELECT purchase_id,SUM(amount) paid_amount FROM purchase_payments GROUP BY purchase_id) pay ON pay.purchase_id=pu.id
    WHERE (:term='%%' OR LOWER(su.supplier_code) LIKE :term OR LOWER(su.supplier_name) LIKE :term)
      AND pu.status='RECEIVED' AND (CAST(:fromDate AS date) IS NULL OR pu.purchase_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR pu.purchase_date<=:toDate)
    ORDER BY pu.purchase_date DESC LIMIT :limit
    """;
   case SUPPLIER_COUNT -> "SELECT COUNT(*) AS active_supplier_count FROM suppliers WHERE active=TRUE";
   case SUPPLIER_SEARCH -> """
    SELECT supplier_code,supplier_name,contact_person,phone,email,city,state,supplier_type,active
    FROM suppliers WHERE (:term='%%' OR LOWER(supplier_name) LIKE :term OR LOWER(supplier_code) LIKE :term OR phone LIKE :term)
    ORDER BY supplier_name LIMIT :limit
    """;
   case SALES_LEDGER -> """
    SELECT sale_date AS transaction_date,invoice_number AS reference,'SALES' AS transaction_type,
      grand_total AS debit,paid_amount AS credit,balance_amount AS balance
    FROM sales WHERE status='COMPLETED' AND (CAST(:fromDate AS date) IS NULL OR sale_date>=:fromDate)
      AND (CAST(:toDate AS date) IS NULL OR sale_date<=:toDate) AND (:term='%%' OR LOWER(invoice_number) LIKE :term)
    ORDER BY sale_date DESC LIMIT :limit
    """;
   case PURCHASE_LEDGER -> """
    SELECT pu.purchase_date AS transaction_date,pu.purchase_number AS reference,'PURCHASE' AS transaction_type,
      pu.grand_total AS debit,COALESCE(pay.paid_amount,0) AS credit,
      GREATEST(pu.grand_total-COALESCE(pay.paid_amount,0),0) AS balance
    FROM purchases pu LEFT JOIN (SELECT purchase_id,SUM(amount) paid_amount FROM purchase_payments GROUP BY purchase_id) pay ON pay.purchase_id=pu.id
    WHERE pu.status='RECEIVED' AND (CAST(:fromDate AS date) IS NULL OR pu.purchase_date>=:fromDate)
      AND (CAST(:toDate AS date) IS NULL OR pu.purchase_date<=:toDate) AND (:term='%%' OR LOWER(pu.purchase_number) LIKE :term)
    ORDER BY pu.purchase_date DESC LIMIT :limit
    """;
   case EXPENSE_CATEGORY_LIST -> "SELECT name,description,active FROM expense_categories WHERE active=TRUE AND (:term='%%' OR LOWER(name) LIKE :term) ORDER BY name LIMIT :limit";
   case EXPENSE_SUMMARY -> """
    SELECT COUNT(*) AS expense_count,COALESCE(SUM(amount),0) AS expense_total
    FROM expenses WHERE status='ACTIVE' AND (CAST(:fromDate AS date) IS NULL OR expense_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR expense_date<=:toDate)
    """;
   case SALES_RETURN_SUMMARY -> """
    SELECT COUNT(*) AS return_count,COALESCE(SUM(total_return_amount),0) AS returned_amount
    FROM sales_returns WHERE (CAST(:fromDate AS date) IS NULL OR return_date::date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR return_date::date<=:toDate)
    """;
   case SALES_REFUND_SUMMARY -> """
    SELECT COUNT(*) AS refund_count,COALESCE(SUM(amount),0) AS refunded_amount
    FROM sales_refunds WHERE (CAST(:fromDate AS date) IS NULL OR refund_date::date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR refund_date::date<=:toDate)
    """;
   case SALES_CANCELLATION_SUMMARY -> """
    SELECT invoice_number,cancellation_reason,cancelled_at,original_grand_total,
      cancelled_invoice_amount,refund_amount,refund_method,refund_status,receivable_adjustment_amount
    FROM sales_invoice_cancellations
    WHERE (:term='%%' OR LOWER(invoice_number) LIKE :term OR LOWER(cancellation_reason) LIKE :term)
      AND (CAST(:fromDate AS date) IS NULL OR cancelled_at::date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR cancelled_at::date<=:toDate)
    ORDER BY cancelled_at DESC LIMIT :limit
    """;
   case PURCHASE_RETURN_SUMMARY -> """
    SELECT COUNT(*) AS return_count,COALESCE(SUM(total_return_amount),0) AS purchase_return_amount
    FROM purchase_returns WHERE (CAST(:fromDate AS date) IS NULL OR return_date::date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR return_date::date<=:toDate)
    """;
   case SUPPLIER_CREDIT_SUMMARY -> """
    WITH applied AS (SELECT supplier_credit_id,SUM(amount) AS applied_amount FROM supplier_credit_applications GROUP BY supplier_credit_id),
    refunded AS (SELECT supplier_credit_id,SUM(amount) AS refunded_amount FROM supplier_refunds GROUP BY supplier_credit_id)
    SELECT COUNT(*) AS credit_count,COALESCE(SUM(sc.amount),0) AS credit_total,
      COALESCE(SUM(a.applied_amount),0) AS applied_total,COALESCE(SUM(r.refunded_amount),0) AS refunded_total
    FROM supplier_credits sc LEFT JOIN applied a ON a.supplier_credit_id=sc.id
    LEFT JOIN refunded r ON r.supplier_credit_id=sc.id
    WHERE (CAST(:fromDate AS date) IS NULL OR sc.credit_date::date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR sc.credit_date::date<=:toDate)
    """;
   case CASH_SESSION_STATUS -> """
    SELECT cr.name AS register_name,crs.status,crs.opened_at,crs.opening_balance,crs.closed_at,
      crs.expected_closing_balance,crs.actual_closing_balance,crs.difference
    FROM cash_register_sessions crs JOIN cash_registers cr ON cr.id=crs.cash_register_id
    WHERE (CAST(:fromDate AS date) IS NULL OR crs.opened_at::date>=:fromDate)
      AND (CAST(:toDate AS date) IS NULL OR crs.opened_at::date<=:toDate)
    ORDER BY crs.opened_at DESC LIMIT :limit
    """;
   case CASH_SESSION_SUMMARY -> """
    SELECT COUNT(*) AS session_count,COUNT(*) FILTER(WHERE status='OPEN') AS open_sessions,
      COUNT(*) FILTER(WHERE status='CLOSED') AS closed_sessions,
      COALESCE(SUM(difference) FILTER(WHERE status='CLOSED'),0) AS net_cash_difference
    FROM cash_register_sessions WHERE (CAST(:fromDate AS date) IS NULL OR opened_at::date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR opened_at::date<=:toDate)
    """;
   case DAILY_CLOSING_SUMMARY -> """
    SELECT business_date,sales_count,sales_total,sales_paid_total,sales_balance_total,purchase_count,purchase_total,
      expense_count,expense_total,cash_expected_total,cash_actual_total,cash_difference_total,closed_at
    FROM daily_closings WHERE (CAST(:fromDate AS date) IS NULL OR business_date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR business_date<=:toDate)
    ORDER BY business_date DESC LIMIT :limit
    """;
   case TAX_RATE_LIST -> """
    SELECT tax_name,gst_rate,cgst_rate,sgst_rate,igst_rate,effective_from,effective_to,active
    FROM tax_rates WHERE active=TRUE AND (effective_to IS NULL OR effective_to>=CURRENT_DATE)
    ORDER BY gst_rate,effective_from DESC LIMIT :limit
    """;
   case ROLE_LIST -> "SELECT name,description,created_at FROM roles ORDER BY name LIMIT :limit";
   case PERMISSION_LIST -> "SELECT module,code,name,description,action,enabled FROM permissions WHERE enabled=TRUE AND (:term='%%' OR LOWER(module) LIKE :term OR LOWER(code) LIKE :term OR LOWER(name) LIKE :term) ORDER BY module,action LIMIT :limit";
   case SETTINGS_SUMMARY -> """
    SELECT jsonb_build_object(
      'business_profile',(SELECT to_jsonb(x) FROM (SELECT business_name,legal_name,gstin,pan,registered_address,shop_address,city,state,state_code,pincode,phone,email,currency,time_zone FROM business_profile_settings ORDER BY id DESC LIMIT 1) x),
      'invoice_document',(SELECT to_jsonb(x) FROM (SELECT invoice_prefix,number_padding,fy_reset_policy,print_page_size,copy_count,show_gst_breakdown,show_hsn_sac,terms_and_conditions,footer_text FROM invoice_document_settings ORDER BY id DESC LIMIT 1) x),
      'financial_year',(SELECT to_jsonb(x) FROM (SELECT fy_label,start_date,end_date,period_lock_date,prevent_locked_period_edits,is_current FROM financial_year_settings WHERE is_current=TRUE ORDER BY id DESC LIMIT 1) x)
    ) AS settings_summary
    """;
   case REPORTS_OVERVIEW -> """
    SELECT (SELECT COUNT(*) FROM sales WHERE status='COMPLETED' AND sale_date=CURRENT_DATE) AS today_invoice_count,
      (SELECT COALESCE(SUM(grand_total),0) FROM sales WHERE status='COMPLETED' AND sale_date=CURRENT_DATE) AS today_sales,
      (SELECT COUNT(*) FROM purchases WHERE status='RECEIVED' AND purchase_date=CURRENT_DATE) AS today_purchase_count,
      (SELECT COALESCE(SUM(grand_total),0) FROM purchases WHERE status='RECEIVED' AND purchase_date=CURRENT_DATE) AS today_purchase_total,
      (SELECT COUNT(*) FROM products WHERE active=TRUE) AS active_products,
      (SELECT COUNT(*) FROM products WHERE active=TRUE AND GREATEST(qty-quarantine_qty-scrap_qty,0)<=minimum_stock) AS low_stock_products,
      (SELECT COALESCE(SUM(amount),0) FROM expenses WHERE status='ACTIVE' AND expense_date=CURRENT_DATE) AS today_expenses
    """;
   case AUDIT_SEARCH -> """
    SELECT created_at,username,action,entity_type,entity_id,description FROM audit_logs
    WHERE (:term='%%' OR LOWER(username) LIKE :term OR LOWER(entity_type) LIKE :term OR LOWER(entity_id) LIKE :term OR LOWER(description) LIKE :term)
      AND (CAST(:fromDate AS date) IS NULL OR created_at::date>=:fromDate) AND (CAST(:toDate AS date) IS NULL OR created_at::date<=:toDate)
    ORDER BY created_at DESC LIMIT :limit
    """;
   case UNSUPPORTED -> throw new IllegalArgumentException("Unsupported ERP query");
  };
  return jdbc.queryForList(sql,p);
 }
 private String description(BusinessOperation op){return switch(op){
  case PRODUCT_SEARCH -> "Active product catalogue results";case STOCK_LOOKUP -> "Exact product stock details";case PRODUCT_COUNT -> "Active product count";
  case CATEGORY_LIST -> "Active product categories";case BRAND_LIST -> "Active product brands";
  case LOW_STOCK -> "Products at or below their available minimum stock";case STOCK_VALUATION -> "Current inventory valuation based on stored prices";
  case INVENTORY_MOVEMENTS -> "Inventory movement history";case SALES_SUMMARY -> "Completed sales invoice totals";
  case SALES_INVOICE_SEARCH -> "Sales invoice search results";case PURCHASE_SEARCH -> "Purchase invoice search results";
  case SALES_TOP_PRODUCTS -> "Best-selling products by quantity";case SALES_PAYMENT_BREAKDOWN -> "Recorded sales payments by method";
  case PURCHASE_SUMMARY -> "Received purchase totals";case PURCHASE_PAYMENT_SUMMARY -> "Recorded purchase payments by method";
  case CUSTOMER_SEARCH -> "Customer master results";case CUSTOMER_COUNT -> "Active customer count";case CUSTOMER_BALANCES -> "Outstanding balances on completed customer invoices";case CUSTOMER_LEDGER -> "Customer sales ledger entries";
  case SUPPLIER_SEARCH -> "Supplier master results";case SUPPLIER_COUNT -> "Active supplier count";case SUPPLIER_LEDGER -> "Supplier purchase ledger entries";case EXPENSE_SUMMARY -> "Active expenses";case EXPENSE_CATEGORY_LIST -> "Active expense categories";case SALES_LEDGER -> "Sales ledger entries";case PURCHASE_LEDGER -> "Purchase ledger entries";
  case SALES_RETURN_SUMMARY -> "Sales return totals";case SALES_REFUND_SUMMARY -> "Sales refund totals";
  case SALES_CANCELLATION_SUMMARY -> "Issued sales invoice cancellation records";
  case PURCHASE_RETURN_SUMMARY -> "Purchase return totals";case SUPPLIER_CREDIT_SUMMARY -> "Supplier credits, applications and refunds";
  case CASH_SESSION_STATUS -> "Cash register session status";case CASH_SESSION_SUMMARY -> "Cash register session summary";
  case DAILY_CLOSING_SUMMARY -> "Daily closing records";case TAX_RATE_LIST -> "Active GST tax rates";case ROLE_LIST -> "Configured roles";case PERMISSION_LIST -> "Enabled permission catalogue";case SETTINGS_SUMMARY -> "Non-secret business and invoice settings";case REPORTS_OVERVIEW -> "Current-day operational dashboard metrics";
  case AUDIT_SEARCH -> "Audit event history";case UNSUPPORTED -> "Unsupported ERP query";
 };}
}
