package com.example.demo.repository;

import com.example.demo.entity.NotificationJob;
import com.example.demo.enums.NotificationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Modifying;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.time.Instant;

@Repository
public interface NotificationJobRepository
        extends JpaRepository<NotificationJob, UUID> {

    Optional<NotificationJob> findByIdAndTenantId(
            UUID id, UUID tenantId);

    Optional<NotificationJob> findByTenantIdAndIdempotencyKey(
            UUID tenantId, String idempotencyKey);

    boolean existsByTenantIdAndIdempotencyKey(
            UUID tenantId, String idempotencyKey);

    List<NotificationJob> findByTenantIdAndCampaignIdAndStatus(
            UUID tenantId,
            UUID campaignId,
            NotificationStatus status);

    long countByTenantIdAndCampaignId(
            UUID tenantId, UUID campaignId);

    long countByTenantIdAndCampaignIdAndStatus(
            UUID tenantId,
            UUID campaignId,
            NotificationStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT j FROM NotificationJob j
        WHERE j.id = :id
        AND j.tenantId = :tenantId
        """)
    Optional<NotificationJob> findForUpdate(
            @Param("id") UUID id,
            @Param("tenantId") UUID tenantId);

    @Query(value = """
        SELECT *
        FROM notification_jobs
        WHERE status = 'PENDING'
        AND next_attempt_at <= CURRENT_TIMESTAMP
        ORDER BY next_attempt_at, id
        LIMIT 20
        FOR UPDATE SKIP LOCKED
        """, nativeQuery = true)
    List<NotificationJob> findPendingJobsForUpdate();

    @Modifying
    @Query(value = """
        UPDATE notification_jobs
        SET status = 'PENDING',
            processing_started_at = NULL,
            next_attempt_at = CURRENT_TIMESTAMP,
            updated_at = CURRENT_TIMESTAMP
        WHERE status = 'PROCESSING'
        AND processing_started_at < :cutoff
        """, nativeQuery = true)
    int recoverStuckJobs(@Param("cutoff") Instant cutoff);



   @Modifying
   @Query(value = """
   UPDATE notification_jobs
   SET status = 'PENDING',
           retry_count = 0,
           next_attempt_at = CURRENT_TIMESTAMP,
           processing_started_at = NULL,
           sent_at = NULL,
           last_error = NULL,
           updated_at = CURRENT_TIMESTAMP
   WHERE tenant_id = :tenantId
   AND campaign_id = :campaignId
   AND status = 'FAILED'
   """, nativeQuery = true)
   int retryFailedJobs(
           @Param("tenantId") UUID tenantId,
           @Param("campaignId") UUID campaignId);

}
