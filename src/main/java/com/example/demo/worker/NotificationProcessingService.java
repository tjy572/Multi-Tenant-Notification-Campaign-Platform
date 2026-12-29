package com.example.demo.worker;

import com.example.demo.compliance.ComplianceService;
import com.example.demo.dto.ProviderRequest;
import com.example.demo.dto.ProviderResponse;
import com.example.demo.entity.Campaign;
import com.example.demo.entity.NotificationJob;
import com.example.demo.entity.Recipient;
import com.example.demo.provider.SimulatedProviderService;
import com.example.demo.repository.CampaignRepository;
import com.example.demo.repository.RecipientRepository;

import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Optional;

@Service
public class NotificationProcessingService {

    private final CampaignRepository campaignRepository;
    private final RecipientRepository recipientRepository;
    private final SimulatedProviderService providerService;
    private final NotificationResultService resultService;
    private final ComplianceService complianceService;

    public NotificationProcessingService(
            CampaignRepository campaignRepository,
            RecipientRepository recipientRepository,
            SimulatedProviderService providerService,
            NotificationResultService resultService,
            ComplianceService complianceService) {

        this.campaignRepository = campaignRepository;
        this.recipientRepository = recipientRepository;
        this.providerService = providerService;
        this.resultService = resultService;
        this.complianceService = complianceService;
    }

    public void process(NotificationJob job) {

        Campaign campaign = campaignRepository
                .findByIdAndTenantId(
                        job.getCampaignId(),
                        job.getTenantId())
                .orElseThrow();

        Recipient recipient = recipientRepository
                .findByIdAndTenantId(
                        job.getRecipientId(),
                        job.getTenantId())
                .orElseThrow();

        // Rule 1: Suppression list
        if (complianceService.isSuppressed(
                job.getTenantId(),
                recipient.getId())) {

            resultService.skip(
                    job,
                    "Recipient opted out");

            return;
        }

        // Rule 2: Quiet hours
        Optional<Instant> deferredUntil =
                complianceService.getDeferredUntil(
                        campaign,
                        recipient,
                        Instant.now());

        if (deferredUntil.isPresent()) {

            resultService.defer(
                    job,
                    deferredUntil.get());

            return;
        }

        // Determine notification destination
        String destination = switch (
                campaign.getChannel()) {

            case EMAIL -> recipient.getEmail();

            case SMS -> recipient.getPhone();

            case PUSH -> recipient.getRecipientId();
        };

        ProviderRequest request = new ProviderRequest(
                job.getTenantId(),
                job.getCampaignId(),
                job.getId(),
                job.getIdempotencyKey(),
                destination,
                campaign.getMessage()
        );

        ProviderResponse response =
                providerService.send(
                        campaign.getChannel(),
                        request);

        resultService.complete(job, response);
    }
}