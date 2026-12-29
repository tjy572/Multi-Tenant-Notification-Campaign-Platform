package com.example.demo.worker;

import com.example.demo.entity.NotificationJob;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class NotificationWorker {

    private static final Logger log =
            LoggerFactory.getLogger(
                    NotificationWorker.class);

    private final NotificationClaimService claimService;
    private final NotificationProcessingService processingService;

    public NotificationWorker(
            NotificationClaimService claimService,
            NotificationProcessingService processingService) {

        this.claimService = claimService;
        this.processingService = processingService;
    }

    @Scheduled(fixedDelay = 2000, initialDelay = 5000)
    public void processPendingNotifications() {

        List<NotificationJob> jobs =
                claimService.claimPendingJobs();

        if (jobs.isEmpty()) {
            return;
        }

        log.info(
                "Claimed {} notification jobs",
                jobs.size());

        for (NotificationJob job : jobs) {

            try {

                processingService.process(job);

            } catch (Exception e) {

                log.error(
                    "tenantId={} campaignId={} notificationId={} retryCount={} status=PROCESSING errorType={}",
                    job.getTenantId(),
                    job.getCampaignId(),
                    job.getId(),
                    job.getRetryCount(),
                    e.getClass().getSimpleName()
                );
            }
        }
    }
}
