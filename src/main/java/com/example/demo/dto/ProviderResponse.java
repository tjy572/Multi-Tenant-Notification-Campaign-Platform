package com.example.demo.dto;

import com.example.demo.enums.DeliveryStatus;

public record ProviderResponse(

    DeliveryStatus status,
    String providerMessageId,
    String message,
    int latencyMs

) {
}
