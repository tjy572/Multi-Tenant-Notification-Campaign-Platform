package com.example.demo.repository;

import com.example.demo.entity.DeliveryAttempt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface DeliveryAttemptRepository
        extends JpaRepository<DeliveryAttempt, UUID> {

    List<DeliveryAttempt>
        findByTenantIdAndNotificationJobIdOrderByAttemptNumberAsc(
            UUID tenantId, UUID notificationJobId);

    Optional<DeliveryAttempt>
        findFirstByTenantIdAndNotificationJobIdOrderByAttemptNumberDesc(
            UUID tenantId, UUID notificationJobId);

    long countByTenantIdAndNotificationJobId(
            UUID tenantId, UUID notificationJobId);
}
