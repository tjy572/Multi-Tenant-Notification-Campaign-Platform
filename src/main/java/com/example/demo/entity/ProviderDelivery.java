package com.example.demo.entity;

import com.example.demo.enums.Channel;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "provider_deliveries")
public class ProviderDelivery {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "notification_job_id", nullable = false)
    private UUID notificationJobId;

    @Column(name = "idempotency_key",
            nullable = false, length = 255)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Channel channel;

    @Column(name = "provider_message_id",
            nullable = false, length = 100)
    private String providerMessageId;

    @Column(name = "latency_ms", nullable = false)
    private int latencyMs;

    @Column(name = "delivered_at",
            nullable = false, updatable = false)
    private Instant deliveredAt;

    public ProviderDelivery() {
    }

    @PrePersist
    protected void onCreate() {
        deliveredAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public void setTenantId(UUID tenantId) {
        this.tenantId = tenantId;
    }

    public UUID getNotificationJobId() {
        return notificationJobId;
    }

    public void setNotificationJobId(UUID notificationJobId) {
        this.notificationJobId = notificationJobId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    public Channel getChannel() {
        return channel;
    }

    public void setChannel(Channel channel) {
        this.channel = channel;
    }

    public String getProviderMessageId() {
        return providerMessageId;
    }

    public void setProviderMessageId(String providerMessageId) {
        this.providerMessageId = providerMessageId;
    }

    public int getLatencyMs() {
        return latencyMs;
    }

    public void setLatencyMs(int latencyMs) {
        this.latencyMs = latencyMs;
    }

    public Instant getDeliveredAt() {
        return deliveredAt;
    }
}
