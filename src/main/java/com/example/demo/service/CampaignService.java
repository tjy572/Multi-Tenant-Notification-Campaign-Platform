package com.example.demo.service;

import com.example.demo.dto.*;
import com.example.demo.entity.*;
import com.example.demo.enums.*;
import com.example.demo.repository.*;
import com.example.demo.compliance.ComplianceService;

import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

@Service
public class CampaignService {

    private final TenantRepository tenantRepository;
    private final CampaignRepository campaignRepository;
    private final RecipientRepository recipientRepository;
    private final NotificationJobRepository jobRepository;
    private final ComplianceService complianceService;
    private final CsvImportService csvImportService;
    private final EntityManager entityManager;

    public CampaignService(
            TenantRepository tenantRepository,
            CampaignRepository campaignRepository,
            RecipientRepository recipientRepository,
            NotificationJobRepository jobRepository,
            ComplianceService complianceService,
            CsvImportService csvImportService,
            EntityManager entityManager) {

        this.tenantRepository = tenantRepository;
        this.campaignRepository = campaignRepository;
        this.recipientRepository = recipientRepository;
        this.jobRepository = jobRepository;
        this.complianceService = complianceService;
        this.csvImportService = csvImportService;
        this.entityManager = entityManager;
    }

    // Create campaign and notification jobs
    @Transactional
    public CampaignResponse createCampaign(
            UUID tenantId,
            CreateCampaignRequest request) {

        validateTenant(tenantId);

        Campaign campaign = new Campaign();

        campaign.setTenantId(tenantId);
        campaign.setName(request.name());
        campaign.setChannel(request.channel());
        campaign.setMessage(request.message());
        campaign.setTransactional(request.transactional());
        campaign.setStatus(CampaignStatus.PENDING);

        campaignRepository.saveAndFlush(campaign);

        UUID campaignId = campaign.getId();

        AtomicInteger processed = new AtomicInteger();

        csvImportService.process(request.file(), row -> {

            validateDestination(request.channel(), row);

            Recipient recipient = recipientRepository
                    .findByTenantIdAndRecipientId(
                            tenantId, row.recipientId())
                    .orElseGet(Recipient::new);

            recipient.setTenantId(tenantId);
            recipient.setRecipientId(row.recipientId());
            recipient.setEmail(row.email());
            recipient.setPhone(row.phone());
            recipient.setTimezone(row.timezone());

            recipientRepository.save(recipient);

            String idempotencyKey =
                    campaignId + ":" + recipient.getId();

            boolean alreadyExists = jobRepository
                    .existsByTenantIdAndIdempotencyKey(
                            tenantId, idempotencyKey);

            if (!alreadyExists) {

                NotificationJob job = new NotificationJob();

                job.setTenantId(tenantId);
                job.setCampaignId(campaignId);
                job.setRecipientId(recipient.getId());
                job.setIdempotencyKey(idempotencyKey);
                
                boolean suppressed = complianceService
                        .isSuppressed(
                                tenantId, recipient.getId());

                if (suppressed) {

                job.setStatus(NotificationStatus.SKIPPED);
                job.setLastError("Recipient opted out");

                } else {

                job.setStatus(NotificationStatus.PENDING);

                complianceService.getDeferredUntil(
                        campaign,
                        recipient,
                        Instant.now()
                ).ifPresent(job::setNextAttemptAt);
                }

                jobRepository.save(job);
            }

            if (processed.incrementAndGet() % 500 == 0) {
                entityManager.flush();
                entityManager.clear();
            }
        });

        entityManager.flush();

        Campaign savedCampaign = findCampaign(
                tenantId, campaignId);

        if (count(tenantId, campaignId,
                NotificationStatus.PENDING) == 0) {

            savedCampaign.setStatus(CampaignStatus.COMPLETED);
        }

        return toResponse(savedCampaign);
    }

    // Get all campaigns for a tenant
    @Transactional(readOnly = true)
    public List<CampaignResponse> getCampaigns(UUID tenantId) {

        validateTenant(tenantId);

        return campaignRepository
                .findByTenantIdOrderByCreatedAtDesc(tenantId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    // Get one campaign
    @Transactional(readOnly = true)
    public CampaignResponse getCampaign(
            UUID tenantId, UUID campaignId) {

        return toResponse(findCampaign(tenantId, campaignId));
    }

    // Validate tenant
    private void validateTenant(UUID tenantId) {

        if (!tenantRepository.existsById(tenantId)) {
            throw new IllegalArgumentException(
                    "Tenant does not exist");
        }
    }

    // Retrieve tenant-scoped campaign
    private Campaign findCampaign(
            UUID tenantId, UUID campaignId) {

        return campaignRepository
                .findByIdAndTenantId(campaignId, tenantId)
                .orElseThrow(() ->
                        new java.util.NoSuchElementException(
                                "Campaign not found"));
    }

    // Validate channel destination
    private void validateDestination(
            Channel channel, RecipientCsvRow row) {

        if (channel == Channel.EMAIL) {

            if (row.email() == null
                    || !row.email().matches(
                            "^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {

                throw new IllegalArgumentException(
                        "Invalid email destination");
            }
        }

        if (channel == Channel.SMS) {

            if (row.phone() == null
                    || !row.phone().matches(
                            "^\\+?[0-9]{7,15}$")) {

                throw new IllegalArgumentException(
                        "Invalid phone destination");
            }
        }
    }

    // Count jobs by status
    private long count(
            UUID tenantId,
            UUID campaignId,
            NotificationStatus status) {

        return jobRepository
                .countByTenantIdAndCampaignIdAndStatus(
                        tenantId, campaignId, status);
    }

    // Convert entity to response DTO
    private CampaignResponse toResponse(Campaign campaign) {

        UUID tenantId = campaign.getTenantId();
        UUID campaignId = campaign.getId();

        long pending = count(
                tenantId, campaignId,
                NotificationStatus.PENDING);

        long processing = count(
                tenantId, campaignId,
                NotificationStatus.PROCESSING);

        long sent = count(
                tenantId, campaignId,
                NotificationStatus.SENT);

        long failed = count(
                tenantId, campaignId,
                NotificationStatus.FAILED);

        long skipped = count(
                tenantId, campaignId,
                NotificationStatus.SKIPPED);

        CampaignStatistics statistics =
                new CampaignStatistics(
                        pending + processing + sent
                                + failed + skipped,
                        pending,
                        processing,
                        sent,
                        failed,
                        skipped
                );

        return new CampaignResponse(
                campaign.getId(),
                campaign.getTenantId(),
                campaign.getName(),
                campaign.getChannel(),
                campaign.getMessage(),
                campaign.isTransactional(),
                campaign.getStatus(),
                statistics,
                campaign.getCreatedAt(),
                campaign.getUpdatedAt()
        );
    }
}
