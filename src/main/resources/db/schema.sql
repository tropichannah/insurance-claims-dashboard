-- Insurance Claims Dashboard schema
-- Relational design: a policyholder owns policies; a policy has claims;
-- every claim keeps an append-only history of its status changes.
-- Written in portable SQL (runs on H2 in MySQL mode; the same design
-- maps directly to MySQL/PostgreSQL).

DROP TABLE IF EXISTS claim_status_history;
DROP TABLE IF EXISTS claims;
DROP TABLE IF EXISTS policies;
DROP TABLE IF EXISTS policyholders;

CREATE TABLE policyholders (
    id          BIGINT       PRIMARY KEY AUTO_INCREMENT,
    first_name  VARCHAR(60)  NOT NULL,
    last_name   VARCHAR(60)  NOT NULL,
    email       VARCHAR(120) NOT NULL UNIQUE,
    state       VARCHAR(2)   NOT NULL,
    created_at  DATE         NOT NULL
);

CREATE TABLE policies (
    id              BIGINT        PRIMARY KEY AUTO_INCREMENT,
    policy_number   VARCHAR(20)   NOT NULL UNIQUE,
    policyholder_id BIGINT        NOT NULL,
    product_line    VARCHAR(40)   NOT NULL,   -- Disability, Life, Accident, Critical Illness
    coverage_amount DECIMAL(12,2) NOT NULL CHECK (coverage_amount > 0),
    premium_monthly DECIMAL(10,2) NOT NULL CHECK (premium_monthly >= 0),
    effective_date  DATE          NOT NULL,
    status          VARCHAR(20)   NOT NULL DEFAULT 'Active',
    CONSTRAINT fk_policies_policyholder
        FOREIGN KEY (policyholder_id) REFERENCES policyholders (id)
);

CREATE TABLE claims (
    id              BIGINT        PRIMARY KEY AUTO_INCREMENT,
    claim_number    VARCHAR(20)   NOT NULL UNIQUE,
    policy_id       BIGINT        NOT NULL,
    claim_type      VARCHAR(40)   NOT NULL,   -- matches the policy product line
    status          VARCHAR(20)   NOT NULL DEFAULT 'Submitted',
    amount_claimed  DECIMAL(12,2) NOT NULL CHECK (amount_claimed > 0),
    amount_approved DECIMAL(12,2) NULL CHECK (amount_approved IS NULL OR amount_approved >= 0),
    date_filed      DATE          NOT NULL,
    date_decided    DATE          NULL,
    description     VARCHAR(500)  NOT NULL,
    CONSTRAINT fk_claims_policy
        FOREIGN KEY (policy_id) REFERENCES policies (id),
    CONSTRAINT chk_claim_status
        CHECK (status IN ('Submitted', 'In Review', 'Approved', 'Denied', 'Paid'))
);

-- Append-only audit trail: one row per status change, never updated.
-- This is what lets the dashboard answer "how did this claim get here?"
CREATE TABLE claim_status_history (
    id          BIGINT       PRIMARY KEY AUTO_INCREMENT,
    claim_id    BIGINT       NOT NULL,
    from_status VARCHAR(20)  NULL,            -- NULL for the initial filing
    to_status   VARCHAR(20)  NOT NULL,
    note        VARCHAR(300) NULL,
    changed_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_history_claim
        FOREIGN KEY (claim_id) REFERENCES claims (id)
);

-- Indexes for the dashboard's hot paths: filter by status/type,
-- look up claims for a policy, and load a claim's history in order.
CREATE INDEX idx_claims_status       ON claims (status);
CREATE INDEX idx_claims_type         ON claims (claim_type);
CREATE INDEX idx_claims_date_filed   ON claims (date_filed);
CREATE INDEX idx_claims_policy       ON claims (policy_id);
CREATE INDEX idx_history_claim_time  ON claim_status_history (claim_id, changed_at);
CREATE INDEX idx_policies_holder     ON policies (policyholder_id);
