package com.example.demo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record ProviderRequest(

    @NotNull
    UUID tenantId,

    @NotNull
    UUID campaignId,

    @NotNull
    UUID notificationId,

    @NotBlank
    String idempotencyKey,

    @NotBlank
    String destination,

    @NotBlank
    String message

) {
}
