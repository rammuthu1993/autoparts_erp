INSERT INTO sales_payment_statuses (code, label, sort_order, active)
VALUES ('SETTLED', 'Settled', 25, TRUE)
ON CONFLICT (code) DO NOTHING;
