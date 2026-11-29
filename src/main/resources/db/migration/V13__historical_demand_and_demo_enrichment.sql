CREATE TABLE demand_observations (
    id BIGSERIAL PRIMARY KEY,
    product_id BIGINT NOT NULL REFERENCES products(id),
    location_id BIGINT NOT NULL REFERENCES locations(id),
    observation_date DATE NOT NULL,
    units_sold INTEGER NOT NULL CHECK (units_sold >= 0),
    unit_price NUMERIC(12, 2) NOT NULL CHECK (unit_price >= 0),
    revenue NUMERIC(14, 2) NOT NULL CHECK (revenue >= 0),
    source VARCHAR(40) NOT NULL DEFAULT 'DEMO_HISTORY',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_demand_obs_prod_loc_date UNIQUE (product_id, location_id, observation_date)
);

CREATE INDEX idx_demand_obs_date ON demand_observations(observation_date);
CREATE INDEX idx_demand_obs_prod_loc_date ON demand_observations(product_id, location_id, observation_date);

CREATE TABLE forecast_provisioning_runs (
    id BIGSERIAL PRIMARY KEY,
    status VARCHAR(30) NOT NULL CHECK (status IN ('SUCCESS', 'PARTIAL', 'UNAVAILABLE', 'FAILED')),
    model_version VARCHAR(100),
    requested_series INTEGER NOT NULL DEFAULT 0 CHECK (requested_series >= 0),
    succeeded_series INTEGER NOT NULL DEFAULT 0 CHECK (succeeded_series >= 0),
    failed_series INTEGER NOT NULL DEFAULT 0 CHECK (failed_series >= 0),
    error_message VARCHAR(1000),
    triggered_by VARCHAR(100) NOT NULL,
    started_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMP
);

CREATE INDEX idx_forecast_provisioning_runs_started ON forecast_provisioning_runs(started_at DESC, id DESC);

ALTER TABLE products
    ADD COLUMN preferred_supplier_id BIGINT REFERENCES suppliers(id);

ALTER TABLE replenishment_recommendations
    ADD COLUMN incoming_po_quantity INTEGER NOT NULL DEFAULT 0 CHECK (incoming_po_quantity >= 0),
    ADD COLUMN incoming_transfer_quantity INTEGER NOT NULL DEFAULT 0 CHECK (incoming_transfer_quantity >= 0),
    ADD COLUMN preferred_supplier_id BIGINT REFERENCES suppliers(id);
