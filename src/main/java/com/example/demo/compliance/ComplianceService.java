package com.example.demo.compliance;

import com.example.demo.entity.Campaign;
import com.example.demo.entity.Recipient;
import com.example.demo.enums.Channel;
import com.example.demo.repository.SuppressionListRepository;

import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Optional;
import java.util.UUID;

@Service
public class ComplianceService {

    private static final LocalTime QUIET_START =
            LocalTime.of(22, 0);

    private static final LocalTime QUIET_END =
            LocalTime.of(8, 0);

    private final SuppressionListRepository suppressionRepository;

    public ComplianceService(
            SuppressionListRepository suppressionRepository) {

        this.suppressionRepository = suppressionRepository;
    }

    // Check whether recipient has opted out
    public boolean isSuppressed(
            UUID tenantId, UUID recipientId) {

        return suppressionRepository
                .existsByTenantIdAndRecipientId(
                        tenantId, recipientId);
    }

    // Determine whether notification must be delayed
    public Optional<Instant> getDeferredUntil(
            Campaign campaign,
            Recipient recipient,
            Instant now) {

        // Transactional notifications bypass quiet hours
        if (campaign.isTransactional()) {
            return Optional.empty();
        }

        // Quiet hours only apply to SMS and PUSH
        if (campaign.getChannel() == Channel.EMAIL) {
            return Optional.empty();
        }

        ZoneId zone = ZoneId.of(recipient.getTimezone());

        ZonedDateTime localNow = now.atZone(zone);

        LocalTime localTime = localNow.toLocalTime();

        boolean quietHours =
                !localTime.isBefore(QUIET_START)
                || localTime.isBefore(QUIET_END);

        if (!quietHours) {
            return Optional.empty();
        }

        ZonedDateTime nextAllowedTime =
                localNow.toLocalDate()
                        .atTime(QUIET_END)
                        .atZone(zone);

        if (!localTime.isBefore(QUIET_START)) {
            nextAllowedTime = nextAllowedTime.plusDays(1);
        }

        return Optional.of(nextAllowedTime.toInstant());
    }
}
