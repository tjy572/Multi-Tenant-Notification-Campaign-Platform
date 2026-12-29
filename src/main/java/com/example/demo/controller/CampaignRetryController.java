package com.example.demo.controller;

import com.example.demo.dto.RetryFailuresResponse;
import com.example.demo.service.CampaignRetryService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/campaigns")
public class CampaignRetryController {

    private final CampaignRetryService retryService;

    public CampaignRetryController(
            CampaignRetryService retryService) {

        this.retryService = retryService;
    }

    @PostMapping("/{id}/retry-failures")
    public ResponseEntity<RetryFailuresResponse>
            retryFailures(

            @RequestHeader("X-Tenant-Id")
            UUID tenantId,

            @PathVariable("id")
            UUID campaignId) {

        RetryFailuresResponse response =
                retryService.retryFailures(
                        tenantId,
                        campaignId);

        return ResponseEntity.accepted()
                .body(response);
    }
}
