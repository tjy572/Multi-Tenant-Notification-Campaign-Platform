package com.example.demo.dto;

public record CampaignStatistics(

    long total,
    long pending,
    long processing,
    long sent,
    long failed,
    long skipped

) {
}
