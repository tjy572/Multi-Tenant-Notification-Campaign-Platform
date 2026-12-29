package com.example.demo.repository;

import com.example.demo.entity.Campaign;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CampaignRepository
        extends JpaRepository<Campaign, UUID> {

    List<Campaign> findByTenantIdOrderByCreatedAtDesc(
            UUID tenantId);

    Optional<Campaign> findByIdAndTenantId(
            UUID id, UUID tenantId);

    
    @Modifying
    @Query(value = """
        WITH campaign_summary AS (
            SELECT
                tenant_id,
                campaign_id,
                CASE
                    WHEN COUNT(*) FILTER (
                        WHERE status = 'PENDING'
                    ) = COUNT(*)
                    AND COUNT(*) FILTER (
                        WHERE retry_count > 0
                    ) = 0
                    THEN 'PENDING'

                    WHEN COUNT(*) FILTER (
                        WHERE status IN ('PENDING', 'PROCESSING')
                    ) > 0
                    THEN 'PROCESSING'

                    WHEN COUNT(*) FILTER (
                        WHERE status = 'FAILED'
                    ) > 0
                    THEN 'FAILED'

                    ELSE 'COMPLETED'
                END AS new_status
            FROM notification_jobs
            GROUP BY tenant_id, campaign_id
        )
        UPDATE campaigns c
        SET status = s.new_status,
            updated_at = CURRENT_TIMESTAMP
        FROM campaign_summary s
        WHERE c.id = s.campaign_id
        AND c.tenant_id = s.tenant_id
        AND c.status <> s.new_status
        """, nativeQuery = true)
    int synchronizeCampaignStatuses();

}
