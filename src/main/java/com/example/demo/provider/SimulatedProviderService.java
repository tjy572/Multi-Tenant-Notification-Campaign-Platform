package com.example.demo.provider;

import com.example.demo.dto.ProviderRequest;
import com.example.demo.dto.ProviderResponse;
import com.example.demo.entity.Campaign;
import com.example.demo.entity.NotificationJob;
import com.example.demo.entity.ProviderDelivery;
import com.example.demo.enums.Channel;
import com.example.demo.enums.DeliveryStatus;
import com.example.demo.repository.CampaignRepository;
import com.example.demo.repository.NotificationJobRepository;
import com.example.demo.repository.ProviderDeliveryRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class SimulatedProviderService {

    private static final Logger log =
            LoggerFactory.getLogger(
                    SimulatedProviderService.class);

    private static final double FAILURE_RATE = 0.20;

    private final ChannelRateLimiter rateLimiter;
    private final ProviderDeliveryRepository deliveryRepository;
    private final NotificationJobRepository jobRepository;
    private final CampaignRepository campaignRepository;

    public SimulatedProviderService(
            ChannelRateLimiter rateLimiter,
            ProviderDeliveryRepository deliveryRepository,
            NotificationJobRepository jobRepository,
            CampaignRepository campaignRepository) {

        this.rateLimiter = rateLimiter;
        this.deliveryRepository = deliveryRepository;
        this.jobRepository = jobRepository;
        this.campaignRepository = campaignRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ProviderResponse send(
            Channel channel,
            ProviderRequest request) {

        NotificationJob job = jobRepository
                .findForUpdate(
                        request.notificationId(),
                        request.tenantId())
                .orElseThrow(() ->
                        new NoSuchElementException(
                                "Notification job not found"));

        if (!job.getCampaignId()
                .equals(request.campaignId())) {

            throw new IllegalArgumentException(
                    "Campaign ID does not match");
        }

        if (!job.getIdempotencyKey()
                .equals(request.idempotencyKey())) {

            throw new IllegalArgumentException(
                    "Invalid idempotency key");
        }

        Campaign campaign = campaignRepository
                .findByIdAndTenantId(
                        request.campaignId(),
                        request.tenantId())
                .orElseThrow(() ->
                        new NoSuchElementException(
                                "Campaign not found"));

        if (campaign.getChannel() != channel) {
            throw new IllegalArgumentException(
                    "Notification channel does not match");
        }

        // Enforce channel rate limit
        if (!rateLimiter.tryAcquire(channel)) {

            logResult(request, channel,
                    DeliveryStatus.RATE_LIMITED);

            return new ProviderResponse(
                    DeliveryStatus.RATE_LIMITED,
                    null,
                    "Channel rate limit exceeded",
                    0);
        }

        // Check previous successful delivery
        Optional<ProviderDelivery> existing =
                deliveryRepository
                    .findByTenantIdAndIdempotencyKey(
                        request.tenantId(),
                        request.idempotencyKey());

        if (existing.isPresent()) {

            ProviderDelivery delivery = existing.get();

            logResult(request, channel,
                    DeliveryStatus.SENT);

            return new ProviderResponse(
                    DeliveryStatus.SENT,
                    delivery.getProviderMessageId(),
                    "Previously delivered",
                    0);
        }

        // Simulate latency between 50 and 200 ms
        int latency = ThreadLocalRandom.current()
                .nextInt(50, 201);

        try {
            Thread.sleep(latency);

        } catch (InterruptedException e) {

            Thread.currentThread().interrupt();

            logResult(request, channel,
                    DeliveryStatus.FAILED);

            return new ProviderResponse(
                    DeliveryStatus.FAILED,
                    null,
                    "Provider interrupted",
                    latency);
        }

        // Simulate 20% random failures
        boolean failed = ThreadLocalRandom.current()
                .nextDouble() < FAILURE_RATE;

        if (failed) {

            logResult(request, channel,
                    DeliveryStatus.FAILED);

            return new ProviderResponse(
                    DeliveryStatus.FAILED,
                    null,
                    "Simulated provider failure",
                    latency);
        }

        // Store successful delivery permanently
        ProviderDelivery delivery =
                new ProviderDelivery();

        delivery.setTenantId(request.tenantId());

        delivery.setNotificationJobId(
                request.notificationId());

        delivery.setIdempotencyKey(
                request.idempotencyKey());

        delivery.setChannel(channel);

        delivery.setProviderMessageId(
                "msg-" + UUID.randomUUID());

        delivery.setLatencyMs(latency);

        deliveryRepository.saveAndFlush(delivery);

        logResult(request, channel,
                DeliveryStatus.SENT);

        return new ProviderResponse(
                DeliveryStatus.SENT,
                delivery.getProviderMessageId(),
                "Notification delivered successfully",
                latency);
    }

    private void logResult(
            ProviderRequest request,
            Channel channel,
            DeliveryStatus status) {

        log.info(
            "tenantId={} campaignId={} notificationId={} channel={} status={}",
            request.tenantId(),
            request.campaignId(),
            request.notificationId(),
            channel,
            status
        );
    }
}
