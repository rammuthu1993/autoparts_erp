CREATE TABLE IF NOT EXISTS stock_velocity_threshold_settings (
    id SMALLINT PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    fast_daily_demand_threshold NUMERIC(12,3) NOT NULL DEFAULT 0.50 CHECK (fast_daily_demand_threshold > 0),
    fast_minimum_units INTEGER NOT NULL DEFAULT 10 CHECK (fast_minimum_units > 0),
    fast_selling_days INTEGER NOT NULL DEFAULT 3 CHECK (fast_selling_days > 0),
    medium_daily_demand_threshold NUMERIC(12,3) NOT NULL DEFAULT 0.15 CHECK (medium_daily_demand_threshold > 0),
    medium_minimum_units INTEGER NOT NULL DEFAULT 3 CHECK (medium_minimum_units > 0),
    medium_selling_days INTEGER NOT NULL DEFAULT 2 CHECK (medium_selling_days > 0),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_velocity_daily_demand_order CHECK (fast_daily_demand_threshold > medium_daily_demand_threshold),
    CONSTRAINT chk_velocity_units_order CHECK (fast_minimum_units > medium_minimum_units),
    CONSTRAINT chk_velocity_days_order CHECK (fast_selling_days >= medium_selling_days)
);
INSERT INTO stock_velocity_threshold_settings (id) VALUES (1) ON CONFLICT (id) DO NOTHING;
