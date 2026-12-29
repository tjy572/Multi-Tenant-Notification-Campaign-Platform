package com.example.demo.dto;

public record RecipientCsvRow(
    String recipientId,
    String email,
    String phone,
    String timezone
) {
}