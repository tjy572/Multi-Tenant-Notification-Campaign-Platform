CREATE TABLE provider_deliveries (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    tenant_id UUID NOT NULL REFERENCES tenants(id),

    notification_job_id UUID NOT NULL,

    idempotency_key VARCHAR(255) NOT NULL,

    channel VARCHAR(10) NOT NULL
        CHECK (channel IN ('EMAIL', 'SMS', 'PUSH')),

    provider_message_id VARCHAR(100) NOT NULL,

    latency_ms INTEGER NOT NULL
        CHECK (latency_ms >= 0),

    delivered_at TIMESTAMPTZ NOT NULL
        DEFAULT CURRENT_TIMESTAMP,

    FOREIGN KEY (tenant_id, notification_job_id)
        REFERENCES notification_jobs(tenant_id, id),

    UNIQUE (tenant_id, idempotency_key),

    UNIQUE (tenant_id, notification_job_id)
);
