package com.example.demo.repository;

import com.example.demo.entity.SuppressionList;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface SuppressionListRepository
        extends JpaRepository<SuppressionList, UUID> {

    boolean existsByTenantIdAndRecipientId(
            UUID tenantId, UUID recipientId);

    Optional<SuppressionList> findByTenantIdAndRecipientId(
            UUID tenantId, UUID recipientId);
}
