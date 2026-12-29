package com.example.demo.worker;

import com.example.demo.dto.ProviderResponse;
import com.example.demo.entity.DeliveryAttempt;
import com.example.demo.entity.NotificationJob;
import com.example.demo.enums.DeliveryStatus;
import com.example.demo.enums.NotificationStatus;
import com.example.demo.repository.DeliveryAttemptRepository;
import com.example.demo.repository.NotificationJobRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NotificationResultServiceTest {

    private NotificationJobRepository jobRepository;
    private DeliveryAttemptRepository attemptRepository;
    private NotificationResultService resultService;

    private NotificationJob job;
    private NotificationJob claimedJob;

    private UUID tenantId;
    private UUID notificationId;
    private UUID campaignId;

    @BeforeEach
    void setUp() {

        jobRepository =
                mock(NotificationJobRepository.class);

        attemptRepository =
                mock(DeliveryAttemptRepository.class);

        resultService = new NotificationResultService(
                jobRepository, attemptRepository);

        tenantId = UUID.randomUUID();
        notificationId = UUID.randomUUID();
        campaignId = UUID.randomUUID();

        Instant processingTime = Instant.now();

        job = new NotificationJob();

        job.setTenantId(tenantId);
        job.setCampaignId(campaignId);
        job.setStatus(NotificationStatus.PROCESSING);
        job.setRetryCount(0);
        job.setMaxRetries(3);
        job.setProcessingStartedAt(processingTime);

        claimedJob = mock(NotificationJob.class);

        when(claimedJob.getId())
                .thenReturn(notificationId);

        when(claimedJob.getTenantId())
                .thenReturn(tenantId);

        when(claimedJob.getProcessingStartedAt())
                .thenReturn(processingTime);

        when(jobRepository.findForUpdate(
                notificationId, tenantId))
                .thenReturn(Optional.of(job));
    }

    private ProviderResponse failedResponse() {

        return new ProviderResponse(
                DeliveryStatus.FAILED,
                null,
                "Simulated provider failure",
                100);
    }

    private ProviderResponse rateLimitedResponse() {

        return new ProviderResponse(
                DeliveryStatus.RATE_LIMITED,
                null,
                "Channel rate limit exceeded",
                0);
    }

    private ProviderResponse successResponse() {

        return new ProviderResponse(
                DeliveryStatus.SENT,
                "msg-test-001",
                "Notification delivered successfully",
                100);
    }

    private void assertRetryDelay(
            Instant before,
            Instant after,
            long expectedSeconds) {

        Instant nextAttempt = job.getNextAttemptAt();

        assertNotNull(nextAttempt);

        assertFalse(nextAttempt.isBefore(
                before.plusSeconds(expectedSeconds)));

        assertFalse(nextAttempt.isAfter(
                after.plusSeconds(expectedSeconds)));
    }

    // Test 1: Successful delivery
    @Test
    void shouldMarkNotificationAsSent() {

        job.setLastError("Previous error");

        resultService.complete(
                claimedJob, successResponse());

        assertEquals(
                NotificationStatus.SENT,
                job.getStatus());

        assertNotNull(job.getSentAt());
        assertNull(job.getLastError());
        assertNull(job.getProcessingStartedAt());

        verify(jobRepository).save(job);
    }

    // Test 2: First retry after 5 seconds
    @Test
    void shouldRetryFirstFailureAfterFiveSeconds() {

        Instant before = Instant.now();

        resultService.complete(
                claimedJob, failedResponse());

        Instant after = Instant.now();

        assertEquals(
                NotificationStatus.PENDING,
                job.getStatus());

        assertEquals(1, job.getRetryCount());

        assertRetryDelay(before, after, 5);

        assertNull(job.getProcessingStartedAt());

        verify(jobRepository).save(job);
    }

    // Test 3: Second retry after 10 seconds
    @Test
    void shouldRetrySecondFailureAfterTenSeconds() {

        job.setRetryCount(1);

        Instant before = Instant.now();

        resultService.complete(
                claimedJob, failedResponse());

        Instant after = Instant.now();

        assertEquals(
                NotificationStatus.PENDING,
                job.getStatus());

        assertEquals(2, job.getRetryCount());

        assertRetryDelay(before, after, 10);
    }

    // Test 4: Third retry after 20 seconds
    @Test
    void shouldRetryThirdFailureAfterTwentySeconds() {

        job.setRetryCount(2);

        Instant before = Instant.now();

        resultService.complete(
                claimedJob, failedResponse());

        Instant after = Instant.now();

        assertEquals(
                NotificationStatus.PENDING,
                job.getStatus());

        assertEquals(3, job.getRetryCount());

        assertRetryDelay(before, after, 20);
    }

    // Test 5: Maximum retries exhausted
    @Test
    void shouldMarkNotificationAsFailedAfterMaxRetries() {

        job.setRetryCount(3);

        resultService.complete(
                claimedJob, failedResponse());

        assertEquals(
                NotificationStatus.FAILED,
                job.getStatus());

        assertEquals(3, job.getRetryCount());

        assertEquals(
                "Simulated provider failure",
                job.getLastError());

        assertNull(job.getProcessingStartedAt());

        verify(jobRepository).save(job);
    }

    // Test 6: Rate limit delays job for 60 seconds
    @Test
    void shouldDeferRateLimitedNotification() {

        Instant before = Instant.now();

        resultService.complete(
                claimedJob, rateLimitedResponse());

        Instant after = Instant.now();

        assertEquals(
                NotificationStatus.PENDING,
                job.getStatus());

        assertRetryDelay(before, after, 60);

        assertEquals(
                "Channel rate limit exceeded",
                job.getLastError());

        assertNull(job.getProcessingStartedAt());
    }

    // Test 7: Rate limiting does not consume retries
    @Test
    void shouldNotIncreaseRetryCountWhenRateLimited() {

        job.setRetryCount(2);

        resultService.complete(
                claimedJob, rateLimitedResponse());

        assertEquals(2, job.getRetryCount());

        assertEquals(
                NotificationStatus.PENDING,
                job.getStatus());
    }

    // Test 8: Suppressed notification
    @Test
    void shouldMarkNotificationAsSkipped() {

        resultService.skip(
                claimedJob, "Recipient opted out");

        assertEquals(
                NotificationStatus.SKIPPED,
                job.getStatus());

        assertEquals(
                "Recipient opted out",
                job.getLastError());

        assertNull(job.getProcessingStartedAt());

        verify(jobRepository).save(job);

        verifyNoInteractions(attemptRepository);
    }

    // Test 9: Quiet hours deferral
    @Test
    void shouldDeferNotificationUntilAllowedTime() {

        Instant deferredUntil =
                Instant.parse("2026-12-30T00:00:00Z");

        resultService.defer(
                claimedJob, deferredUntil);

        assertEquals(
                NotificationStatus.PENDING,
                job.getStatus());

        assertEquals(
                deferredUntil,
                job.getNextAttemptAt());

        assertEquals(0, job.getRetryCount());

        assertNull(job.getProcessingStartedAt());

        verify(jobRepository).save(job);

        verifyNoInteractions(attemptRepository);
    }

    // Test 10: Outdated worker claim
    @Test
    void shouldRejectOutdatedWorkerResult() {

        when(claimedJob.getProcessingStartedAt())
                .thenReturn(
                        job.getProcessingStartedAt()
                                .minusSeconds(300));

        resultService.complete(
                claimedJob, successResponse());

        assertEquals(
                NotificationStatus.PROCESSING,
                job.getStatus());

        assertNull(job.getSentAt());

        verify(jobRepository, never()).save(any());

        verifyNoInteractions(attemptRepository);
    }

    // Test 11: Delivery attempt recording
    @Test
    void shouldRecordDeliveryAttemptCorrectly() {

        when(attemptRepository
                .countByTenantIdAndNotificationJobId(
                        tenantId, job.getId()))
                .thenReturn(2L);

        resultService.complete(
                claimedJob, successResponse());

        ArgumentCaptor<DeliveryAttempt> captor =
                ArgumentCaptor.forClass(
                        DeliveryAttempt.class);

        verify(attemptRepository)
                .save(captor.capture());

        DeliveryAttempt attempt = captor.getValue();

        assertEquals(
                tenantId,
                attempt.getTenantId());

        assertEquals(
                job.getId(),
                attempt.getNotificationJobId());

        assertEquals(
                3,
                attempt.getAttemptNumber());

        assertEquals(
                DeliveryStatus.SENT,
                attempt.getStatus());

        assertEquals(
                "msg-test-001",
                attempt.getProviderResponse());

        assertEquals(
                100,
                attempt.getLatencyMs());

        assertNull(attempt.getErrorMessage());
    }
}
