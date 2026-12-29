package com.example.demo.repository;

import com.example.demo.entity.Recipient;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface RecipientRepository
        extends JpaRepository<Recipient, UUID> {

    Optional<Recipient> findByTenantIdAndRecipientId(
            UUID tenantId, String recipientId);

    Optional<Recipient> findByIdAndTenantId(
            UUID id, UUID tenantId);

    boolean existsByTenantIdAndRecipientId(
            UUID tenantId, String recipientId);
}
