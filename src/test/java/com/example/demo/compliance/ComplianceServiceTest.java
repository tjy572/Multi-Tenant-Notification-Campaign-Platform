package com.example.demo.compliance;

import com.example.demo.entity.Campaign;
import com.example.demo.entity.Recipient;
import com.example.demo.enums.Channel;
import com.example.demo.repository.SuppressionListRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ComplianceServiceTest {

    private SuppressionListRepository suppressionRepository;
    private ComplianceService complianceService;

    private UUID tenantId;
    private UUID recipientId;

    @BeforeEach
    void setUp() {

        suppressionRepository =
                mock(SuppressionListRepository.class);

        complianceService =
                new ComplianceService(suppressionRepository);

        tenantId = UUID.randomUUID();
        recipientId = UUID.randomUUID();
    }

    private Campaign createCampaign(
            Channel channel, boolean transactional) {

        Campaign campaign = new Campaign();

        campaign.setChannel(channel);
        campaign.setTransactional(transactional);

        return campaign;
    }

    private Recipient createRecipient(String timezone) {

        Recipient recipient = new Recipient();
        recipient.setTimezone(timezone);

        return recipient;
    }

    // Test 1: Suppressed recipient
    @Test
    void shouldIdentifySuppressedRecipient() {

        when(suppressionRepository
                .existsByTenantIdAndRecipientId(
                        tenantId, recipientId))
                .thenReturn(true);

        assertTrue(complianceService.isSuppressed(
                tenantId, recipientId));

        verify(suppressionRepository)
                .existsByTenantIdAndRecipientId(
                        tenantId, recipientId);
    }

    // Test 2: Non-suppressed recipient
    @Test
    void shouldAllowNonSuppressedRecipient() {

        when(suppressionRepository
                .existsByTenantIdAndRecipientId(
                        tenantId, recipientId))
                .thenReturn(false);

        assertFalse(complianceService.isSuppressed(
                tenantId, recipientId));
    }

    // Test 3: SMS at 11 PM
    @Test
    void shouldDeferSmsDuringNightQuietHours() {

        Campaign campaign =
                createCampaign(Channel.SMS, false);

        Recipient recipient =
                createRecipient("Asia/Kuala_Lumpur");

        Instant now =
                Instant.parse("2026-12-29T15:00:00Z");

        Optional<Instant> result =
                complianceService.getDeferredUntil(
                        campaign, recipient, now);

        assertEquals(
                Optional.of(Instant.parse(
                        "2026-12-30T00:00:00Z")),
                result);
    }

    // Test 4: SMS at 3 AM
    @Test
    void shouldDeferSmsDuringMorningQuietHours() {

        Campaign campaign =
                createCampaign(Channel.SMS, false);

        Recipient recipient =
                createRecipient("Asia/Kuala_Lumpur");

        Instant now =
                Instant.parse("2026-12-29T19:00:00Z");

        assertEquals(
                Optional.of(Instant.parse(
                        "2026-12-30T00:00:00Z")),
                complianceService.getDeferredUntil(
                        campaign, recipient, now));
    }

    // Test 5: SMS during allowed hours
    @Test
    void shouldAllowSmsDuringDaytime() {

        Campaign campaign =
                createCampaign(Channel.SMS, false);

        Recipient recipient =
                createRecipient("Asia/Kuala_Lumpur");

        Instant now =
                Instant.parse("2026-12-29T06:00:00Z");

        assertTrue(complianceService.getDeferredUntil(
                campaign, recipient, now).isEmpty());
    }

    // Test 6: PUSH during quiet hours
    @Test
    void shouldDeferPushDuringQuietHours() {

        Campaign campaign =
                createCampaign(Channel.PUSH, false);

        Recipient recipient =
                createRecipient("Asia/Kuala_Lumpur");

        Instant now =
                Instant.parse("2026-12-29T15:00:00Z");

        assertEquals(
                Optional.of(Instant.parse(
                        "2026-12-30T00:00:00Z")),
                complianceService.getDeferredUntil(
                        campaign, recipient, now));
    }

    // Test 7: EMAIL bypasses quiet hours
    @Test
    void shouldAllowEmailDuringQuietHours() {

        Campaign campaign =
                createCampaign(Channel.EMAIL, false);

        Recipient recipient =
                createRecipient("Asia/Kuala_Lumpur");

        Instant now =
                Instant.parse("2026-12-29T15:00:00Z");

        assertTrue(complianceService.getDeferredUntil(
                campaign, recipient, now).isEmpty());
    }

    // Test 8: Transactional SMS bypasses quiet hours
    @Test
    void shouldAllowTransactionalSmsDuringQuietHours() {

        Campaign campaign =
                createCampaign(Channel.SMS, true);

        Recipient recipient =
                createRecipient("Asia/Kuala_Lumpur");

        Instant now =
                Instant.parse("2026-12-29T15:00:00Z");

        assertTrue(complianceService.getDeferredUntil(
                campaign, recipient, now).isEmpty());
    }

    // Test 9: Quiet hours begin exactly at 10 PM
    @Test
    void shouldDeferAtExactlyTenPm() {

        Campaign campaign =
                createCampaign(Channel.SMS, false);

        Recipient recipient =
                createRecipient("Asia/Kuala_Lumpur");

        Instant now =
                Instant.parse("2026-12-29T14:00:00Z");

        assertEquals(
                Optional.of(Instant.parse(
                        "2026-12-30T00:00:00Z")),
                complianceService.getDeferredUntil(
                        campaign, recipient, now));
    }

    // Test 10: Quiet hours end exactly at 8 AM
    @Test
    void shouldAllowAtExactlyEightAm() {

        Campaign campaign =
                createCampaign(Channel.SMS, false);

        Recipient recipient =
                createRecipient("Asia/Kuala_Lumpur");

        Instant now =
                Instant.parse("2026-12-30T00:00:00Z");

        assertTrue(complianceService.getDeferredUntil(
                campaign, recipient, now).isEmpty());
    }
}
