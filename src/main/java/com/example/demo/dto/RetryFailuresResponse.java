package com.example.demo.dto;

import java.util.UUID;

public record RetryFailuresResponse(

    UUID campaignId,
    long retriedCount,
    String message

) {
}
