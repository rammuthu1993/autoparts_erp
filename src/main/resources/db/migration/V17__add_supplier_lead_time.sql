-- Supplier replenishment lead time used by inventory reorder-point calculations.
ALTER TABLE suppliers
    ADD COLUMN lead_time_days INTEGER;

ALTER TABLE suppliers
    ADD CONSTRAINT chk_suppliers_lead_time_days
    CHECK (lead_time_days IS NULL OR lead_time_days BETWEEN 0 AND 365);
