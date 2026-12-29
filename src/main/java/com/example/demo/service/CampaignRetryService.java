package com.example.demo.service;

import com.example.demo.dto.RetryFailuresResponse;
import com.example.demo.entity.Campaign;
import com.example.demo.enums.CampaignStatus;
import com.example.demo.repository.CampaignRepository;
import com.example.demo.repository.NotificationJobRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
public class CampaignRetryService {

    private static final Logger log =
            LoggerFactory.getLogger(
                    CampaignRetryService.class);

    private final CampaignRepository campaignRepository;
    private final NotificationJobRepository jobRepository;

    public CampaignRetryService(
            CampaignRepository campaignRepository,
            NotificationJobRepository jobRepository) {

        this.campaignRepository = campaignRepository;
        this.jobRepository = jobRepository;
    }

    @Transactional
    public RetryFailuresResponse retryFailures(
            UUID tenantId,
            UUID campaignId) {

        Campaign campaign = campaignRepository
                .findByIdAndTenantId(
                        campaignId,
                        tenantId)
                .orElseThrow(() ->
                    new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Campaign not found"
                    )
                );

        int retriedCount =
                jobRepository.retryFailedJobs(
                        tenantId,
                        campaignId);

        if (retriedCount > 0) {

            campaign.setStatus(
                    CampaignStatus.PROCESSING);

            campaignRepository.save(campaign);
        }

        log.info(
            "tenantId={} campaignId={} retriedCount={}",
            tenantId,
            campaignId,
            retriedCount
        );

        String message = retriedCount > 0
                ? "Failed notifications queued for retry"
                : "No failed notifications to retry";

        return new RetryFailuresResponse(
                campaignId,
                retriedCount,
                message
        );
    }
}
