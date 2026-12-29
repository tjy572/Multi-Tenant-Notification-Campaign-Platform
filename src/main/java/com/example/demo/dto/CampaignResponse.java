package com.example.demo.dto;

import com.example.demo.enums.Channel;
import com.example.demo.enums.CampaignStatus;
import java.time.Instant;
import java.util.UUID;

public record CampaignResponse(

    UUID id,
    UUID tenantId,
    String name,
    Channel channel,
    String message,
    boolean transactional,
    CampaignStatus status,
    CampaignStatistics statistics,
    Instant createdAt,
    Instant updatedAt

) {
}
