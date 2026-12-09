-- Sales Invoice: Packing & Forwarding and independent Thermal/Estimate bill number sequence

ALTER TABLE sales
    ADD COLUMN IF NOT EXISTS packing_forwarding_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS thermal_bill_number VARCHAR(50);

ALTER TABLE sales
    DROP CONSTRAINT IF EXISTS chk_sales_packing_forwarding;
ALTER TABLE sales
    ADD CONSTRAINT chk_sales_packing_forwarding CHECK (packing_forwarding_amount >= 0);

CREATE UNIQUE INDEX IF NOT EXISTS uq_sales_thermal_bill_number
    ON sales (thermal_bill_number)
    WHERE thermal_bill_number IS NOT NULL;
