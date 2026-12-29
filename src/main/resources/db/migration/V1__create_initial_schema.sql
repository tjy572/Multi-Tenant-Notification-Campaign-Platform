-- 1. Tenants
CREATE TABLE tenants (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(150) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 2. Campaigns
CREATE TABLE campaigns (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    name VARCHAR(150) NOT NULL,
    channel VARCHAR(10) NOT NULL
        CHECK (channel IN ('EMAIL', 'SMS', 'PUSH')),
    message TEXT NOT NULL,
    transactional BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN (
            'PENDING', 'PROCESSING', 'COMPLETED', 'FAILED'
        )),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    UNIQUE (tenant_id, id)
);

-- 3. Recipients
CREATE TABLE recipients (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    recipient_id VARCHAR(100) NOT NULL,
    email VARCHAR(255),
    phone VARCHAR(30),
    timezone VARCHAR(100) NOT NULL DEFAULT 'Asia/Kuala_Lumpur',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    UNIQUE (tenant_id, recipient_id),
    UNIQUE (tenant_id, id)
);

-- 4. Notification Jobs
CREATE TABLE notification_jobs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    campaign_id UUID NOT NULL,
    recipient_id UUID NOT NULL,
    idempotency_key VARCHAR(255) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN (
            'PENDING', 'PROCESSING', 'SENT',
            'FAILED', 'SKIPPED'
        )),
    retry_count INTEGER NOT NULL DEFAULT 0
        CHECK (retry_count >= 0),
    max_retries INTEGER NOT NULL DEFAULT 3
        CHECK (max_retries >= 0),
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processing_started_at TIMESTAMPTZ,
    sent_at TIMESTAMPTZ,
    last_error TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    FOREIGN KEY (tenant_id, campaign_id)
        REFERENCES campaigns(tenant_id, id),

    FOREIGN KEY (tenant_id, recipient_id)
        REFERENCES recipients(tenant_id, id),

    UNIQUE (tenant_id, id),
    UNIQUE (tenant_id, idempotency_key),
    UNIQUE (tenant_id, campaign_id, recipient_id)
);

-- 5. Delivery Attempts
CREATE TABLE delivery_attempts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    notification_job_id UUID NOT NULL,
    attempt_number INTEGER NOT NULL
        CHECK (attempt_number > 0),
    status VARCHAR(20) NOT NULL
        CHECK (status IN ('SENT', 'FAILED', 'RATE_LIMITED')),
    provider_response TEXT,
    error_message TEXT,
    latency_ms INTEGER CHECK (latency_ms >= 0),
    attempted_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    FOREIGN KEY (tenant_id, notification_job_id)
        REFERENCES notification_jobs(tenant_id, id),

    UNIQUE (tenant_id, notification_job_id, attempt_number)
);

-- 6. Suppression List
CREATE TABLE suppression_list (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    recipient_id UUID NOT NULL,
    reason VARCHAR(255),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    FOREIGN KEY (tenant_id, recipient_id)
        REFERENCES recipients(tenant_id, id),

    UNIQUE (tenant_id, recipient_id)
);

-- Database Indexes
CREATE INDEX idx_campaigns_tenant_status
    ON campaigns(tenant_id, status);

CREATE INDEX idx_recipients_tenant_email
    ON recipients(tenant_id, email);

CREATE INDEX idx_recipients_tenant_phone
    ON recipients(tenant_id, phone);

CREATE INDEX idx_jobs_tenant_status
    ON notification_jobs(tenant_id, status);

CREATE INDEX idx_jobs_pending
    ON notification_jobs(next_attempt_at)
    WHERE status = 'PENDING';

CREATE INDEX idx_jobs_processing
    ON notification_jobs(processing_started_at)
    WHERE status = 'PROCESSING';

CREATE INDEX idx_jobs_campaign_status
    ON notification_jobs(tenant_id, campaign_id, status);

CREATE INDEX idx_attempts_job
    ON delivery_attempts(tenant_id, notification_job_id);
