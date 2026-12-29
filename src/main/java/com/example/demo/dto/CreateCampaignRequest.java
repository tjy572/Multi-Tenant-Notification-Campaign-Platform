package com.example.demo.dto;

import com.example.demo.enums.Channel;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.web.multipart.MultipartFile;

public record CreateCampaignRequest(

    @NotBlank(message = "Campaign name is required")
    @Size(max = 150, message = "Name cannot exceed 150 characters")
    String name,

    @NotNull(message = "Channel is required")
    Channel channel,

    @NotBlank(message = "Message is required")
    @Size(max = 5000, message = "Message is too long")
    String message,

    boolean transactional,

    @NotNull(message = "CSV file is required")
    MultipartFile file

) {
}
