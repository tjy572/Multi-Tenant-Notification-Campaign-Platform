package com.example.demo.controller;

import com.example.demo.dto.CampaignResponse;
import com.example.demo.dto.CreateCampaignRequest;
import com.example.demo.service.CampaignService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/campaigns")
public class CampaignController {

    private final CampaignService campaignService;

    public CampaignController(
            CampaignService campaignService) {

        this.campaignService = campaignService;
    }

    // POST /campaigns
    @PostMapping(
        consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<CampaignResponse> createCampaign(

            @RequestHeader("X-Tenant-Id")
            UUID tenantId,

            @Valid @ModelAttribute
            CreateCampaignRequest request) {

        CampaignResponse response =
                campaignService.createCampaign(
                        tenantId, request);

        return ResponseEntity
                .status(HttpStatus.ACCEPTED)
                .body(response);
    }

    // GET /campaigns
    @GetMapping
    public ResponseEntity<List<CampaignResponse>> getCampaigns(

            @RequestHeader("X-Tenant-Id")
            UUID tenantId) {

        return ResponseEntity.ok(
                campaignService.getCampaigns(tenantId));
    }

    // GET /campaigns/{id}
    @GetMapping("/{id}")
    public ResponseEntity<CampaignResponse> getCampaign(

            @RequestHeader("X-Tenant-Id")
            UUID tenantId,

            @PathVariable("id")
            UUID campaignId) {

        return ResponseEntity.ok(
                campaignService.getCampaign(
                        tenantId, campaignId));
    }
}
