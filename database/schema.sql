CREATE TABLE IF NOT EXISTS pricing_run (
    id VARCHAR(36) PRIMARY KEY,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    option_count INTEGER NOT NULL CHECK (option_count > 0),
    elapsed_nanos BIGINT NOT NULL CHECK (elapsed_nanos >= 0),
    average_price DOUBLE PRECISION NOT NULL,
    average_delta DOUBLE PRECISION NOT NULL,
    average_gamma DOUBLE PRECISION NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_pricing_run_created_at ON pricing_run (created_at DESC);
