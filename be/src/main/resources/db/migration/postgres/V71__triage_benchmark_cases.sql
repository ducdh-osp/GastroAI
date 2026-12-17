CREATE TABLE triage_benchmark_cases (
    id BIGSERIAL PRIMARY KEY,
    case_code VARCHAR(40) NOT NULL UNIQUE,
    query_text VARCHAR(1000) NOT NULL,
    expected_emergency BOOLEAN NOT NULL,
    category VARCHAR(120) NOT NULL,
    notes VARCHAR(500) NOT NULL DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

