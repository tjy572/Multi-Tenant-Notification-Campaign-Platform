package com.example.demo.worker;

import com.example.demo.dto.ProviderResponse;
import com.example.demo.entity.DeliveryAttempt;
import com.example.demo.entity.NotificationJob;
import com.example.demo.enums.DeliveryStatus;
import com.example.demo.enums.NotificationStatus;
import com.example.demo.repository.DeliveryAttemptRepository;
import com.example.demo.repository.NotificationJobRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Objects;

@Service
public class NotificationResultService {

    private static final Logger log =
            LoggerFactory.getLogger(
                    NotificationResultService.class);

    private final NotificationJobRepository jobRepository;
    private final DeliveryAttemptRepository attemptRepository;

    public NotificationResultService(
            NotificationJobRepository jobRepository,
            DeliveryAttemptRepository attemptRepository) {

        this.jobRepository = jobRepository;
        this.attemptRepository = attemptRepository;
    }

    @Transactional
    public void complete(
            NotificationJob claimedJob,
            ProviderResponse response) {

        NotificationJob job = jobRepository
                .findForUpdate(
                        claimedJob.getId(),
                        claimedJob.getTenantId())
                .orElseThrow();

        if (job.getStatus() != NotificationStatus.PROCESSING
                || !Objects.equals(
                    job.getProcessingStartedAt(),
                    claimedJob.getProcessingStartedAt())) {

            log.warn(
                "Result rejected: notificationId={} status={} databaseTimestamp={} claimedTimestamp={}",
                job.getId(),
                job.getStatus(),
                job.getProcessingStartedAt(),
                claimedJob.getProcessingStartedAt()
            );

            return;
        }

        int attemptNumber = Math.toIntExact(
                attemptRepository
                    .countByTenantIdAndNotificationJobId(
                        job.getTenantId(),
                        job.getId()) + 1);

        DeliveryAttempt attempt = new DeliveryAttempt();

        attempt.setTenantId(job.getTenantId());
        attempt.setNotificationJobId(job.getId());
        attempt.setAttemptNumber(attemptNumber);
        attempt.setStatus(response.status());
        attempt.setLatencyMs(response.latencyMs());
        attempt.setProviderResponse(
                response.providerMessageId());

        if (response.status() != DeliveryStatus.SENT) {
            attempt.setErrorMessage(response.message());
        }

        attemptRepository.save(attempt);

        Instant now = Instant.now();

        switch (response.status()) {

            case SENT -> {

                job.setStatus(NotificationStatus.SENT);
                job.setSentAt(now);
                job.setLastError(null);
            }

            case RATE_LIMITED -> {

                job.setStatus(NotificationStatus.PENDING);

                job.setNextAttemptAt(
                        now.plusSeconds(60));

                job.setLastError(response.message());
            }

            case FAILED -> {

                job.setLastError(response.message());

                if (job.getRetryCount()
                        < job.getMaxRetries()) {

                    int retryCount =
                            job.getRetryCount() + 1;

                    job.setRetryCount(retryCount);

                    long delay =
                            5L * (1L << (retryCount - 1));

                    job.setStatus(
                            NotificationStatus.PENDING);

                    job.setNextAttemptAt(
                            now.plusSeconds(delay));

                } else {

                    job.setStatus(
                            NotificationStatus.FAILED);
                }
            }
        }

        job.setProcessingStartedAt(null);

        jobRepository.save(job);

        log.info(
            "tenantId={} campaignId={} notificationId={} retryCount={} status={}",
            job.getTenantId(),
            job.getCampaignId(),
            job.getId(),
            job.getRetryCount(),
            job.getStatus()
        );
    }

    @Transactional
    public void skip(
            NotificationJob claimedJob,
            String reason) {

        NotificationJob job = jobRepository
                .findForUpdate(
                        claimedJob.getId(),
                        claimedJob.getTenantId())
                .orElseThrow();

        if (job.getStatus() != NotificationStatus.PROCESSING
                || !Objects.equals(
                        job.getProcessingStartedAt(),
                        claimedJob.getProcessingStartedAt())) {
            return;
        }

        job.setStatus(NotificationStatus.SKIPPED);
        job.setLastError(reason);
        job.setProcessingStartedAt(null);

        jobRepository.save(job);

        log.info(
            "tenantId={} campaignId={} notificationId={} retryCount={} status=SKIPPED",
            job.getTenantId(),
            job.getCampaignId(),
            job.getId(),
            job.getRetryCount()
        );
    }

    @Transactional
    public void defer(
            NotificationJob claimedJob,
            Instant deferredUntil) {

        NotificationJob job = jobRepository
                .findForUpdate(
                        claimedJob.getId(),
                        claimedJob.getTenantId())
                .orElseThrow();

        if (job.getStatus() != NotificationStatus.PROCESSING
                || !Objects.equals(
                        job.getProcessingStartedAt(),
                        claimedJob.getProcessingStartedAt())) {
            return;
        }

        job.setStatus(NotificationStatus.PENDING);
        job.setNextAttemptAt(deferredUntil);
        job.setProcessingStartedAt(null);

        jobRepository.save(job);

        log.info(
            "tenantId={} campaignId={} notificationId={} retryCount={} status=PENDING deferredUntil={}",
            job.getTenantId(),
            job.getCampaignId(),
            job.getId(),
            job.getRetryCount(),
            deferredUntil
        );
    }
}
