package com.example.demo.controller;

import com.example.demo.dto.ProviderRequest;
import com.example.demo.dto.ProviderResponse;
import com.example.demo.enums.Channel;
import com.example.demo.provider.SimulatedProviderService;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/provider")
public class ProviderController {

    private final SimulatedProviderService providerService;

    public ProviderController(
            SimulatedProviderService providerService) {

        this.providerService = providerService;
    }

    @PostMapping("/email/send")
    public ResponseEntity<ProviderResponse> sendEmail(
            @Valid @RequestBody ProviderRequest request) {

        return buildResponse(
                providerService.send(
                        Channel.EMAIL, request));
    }

    @PostMapping("/sms/send")
    public ResponseEntity<ProviderResponse> sendSms(
            @Valid @RequestBody ProviderRequest request) {

        return buildResponse(
                providerService.send(
                        Channel.SMS, request));
    }

    @PostMapping("/push/send")
    public ResponseEntity<ProviderResponse> sendPush(
            @Valid @RequestBody ProviderRequest request) {

        return buildResponse(
                providerService.send(
                        Channel.PUSH, request));
    }

    private ResponseEntity<ProviderResponse> buildResponse(
            ProviderResponse response) {

        return switch (response.status()) {

            case SENT ->
                ResponseEntity.ok(response);

            case FAILED ->
                ResponseEntity.status(503)
                        .body(response);

            case RATE_LIMITED ->
                ResponseEntity.status(429)
                        .body(response);
        };
    }
}
