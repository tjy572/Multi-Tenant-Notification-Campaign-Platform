package com.example.demo.integration;

import com.example.demo.repository.CampaignRepository;
import com.example.demo.repository.NotificationJobRepository;
import com.example.demo.repository.RecipientRepository;
import com.example.demo.enums.NotificationStatus;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CampaignIntegrationTest {

    private static final UUID TENANT_A = UUID.fromString(
            "11111111-1111-1111-1111-111111111111");

    private static final UUID TENANT_B = UUID.fromString(
            "22222222-2222-2222-2222-222222222222");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CampaignRepository campaignRepository;

    @Autowired
    private NotificationJobRepository jobRepository;

    @Autowired
    private RecipientRepository recipientRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private MockMultipartFile createCsv(String content) {

        return new MockMultipartFile(
                "file",
                "recipients.csv",
                "text/csv",
                content.getBytes(StandardCharsets.UTF_8));
    }

    private String validCsv() {

        return """
                recipientId,email,phone
                IT001,alice@example.com,+60123456781
                IT002,bob@example.com,+60123456782
                """;
    }

    private UUID createCampaign(
            UUID tenantId, String csv) throws Exception {

        String campaignName =
                "Integration Test " + UUID.randomUUID();

        mockMvc.perform(
                multipart("/campaigns")
                    .file(createCsv(csv))
                    .header("X-Tenant-Id", tenantId.toString())
                    .param("name", campaignName)
                    .param("channel", "EMAIL")
                    .param("message", "Integration test message")
                    .param("transactional", "false"))
                .andExpect(status().isAccepted());

        return campaignRepository
                .findByTenantIdOrderByCreatedAtDesc(tenantId)
                .stream()
                .filter(c -> campaignName.equals(c.getName()))
                .findFirst()
                .orElseThrow()
                .getId();
    }

    // Test 1: Create campaign with valid CSV
    @Test
    void shouldCreateCampaignWithValidCsv() throws Exception {

        UUID campaignId =
                createCampaign(TENANT_A, validCsv());

        assertTrue(campaignRepository
                .findByIdAndTenantId(campaignId, TENANT_A)
                .isPresent());

        assertEquals(2L, jobRepository
                .countByTenantIdAndCampaignId(
                        TENANT_A, campaignId));

        assertEquals(2L, jobRepository
                .countByTenantIdAndCampaignIdAndStatus(
                        TENANT_A,
                        campaignId,
                        NotificationStatus.PENDING));
    }

    // Test 2: Retrieve campaign list
    @Test
    void shouldRetrieveCampaignList() throws Exception {

        createCampaign(TENANT_A, validCsv());

        mockMvc.perform(
                get("/campaigns")
                    .header("X-Tenant-Id",
                            TENANT_A.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0].tenantId")
                        .value(TENANT_A.toString()));
    }

    // Test 3: Retrieve a specific campaign
    @Test
    void shouldRetrieveCampaignById() throws Exception {

        UUID campaignId =
                createCampaign(TENANT_A, validCsv());

        mockMvc.perform(
                get("/campaigns/{id}", campaignId)
                    .header("X-Tenant-Id",
                            TENANT_A.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id")
                        .value(campaignId.toString()))
                .andExpect(jsonPath("$.channel")
                        .value("EMAIL"))
                .andExpect(jsonPath("$.statistics.total")
                        .value(2))
                .andExpect(jsonPath("$.statistics.pending")
                        .value(2));
    }

    // Test 4: Nonexistent campaign
    @Test
    void shouldReturnNotFoundForUnknownCampaign()
            throws Exception {

        mockMvc.perform(
                get("/campaigns/{id}", UUID.randomUUID())
                    .header("X-Tenant-Id",
                            TENANT_A.toString()))
                .andExpect(status().isNotFound());
    }

    // Test 5: Tenant isolation
    @Test
    void shouldPreventCrossTenantCampaignAccess()
            throws Exception {

        UUID campaignId =
                createCampaign(TENANT_A, validCsv());

        mockMvc.perform(
                get("/campaigns/{id}", campaignId)
                    .header("X-Tenant-Id",
                            TENANT_B.toString()))
                .andExpect(status().isNotFound());
    }

    // Test 6: Invalid CSV
    @Test
    void shouldRejectInvalidCsv() throws Exception {

        String invalidCsv = """
                recipientId,email
                IT001,alice@example.com
                """;

        mockMvc.perform(
                multipart("/campaigns")
                    .file(createCsv(invalidCsv))
                    .header("X-Tenant-Id",
                            TENANT_A.toString())
                    .param("name", "Invalid CSV Test")
                    .param("channel", "EMAIL")
                    .param("message", "Test message")
                    .param("transactional", "false"))
                .andExpect(status().isBadRequest());
    }

    // Test 7: Missing tenant header
    @Test
    void shouldRejectMissingTenantHeader()
            throws Exception {

        mockMvc.perform(get("/campaigns"))
                .andExpect(status().isBadRequest());
    }

    // Test 8: Retry failed notifications
    @Test
    void shouldRetryFailedNotifications()
            throws Exception {

        UUID campaignId =
                createCampaign(TENANT_A, validCsv());

        jdbcTemplate.update("""
                UPDATE notification_jobs
                SET status = 'FAILED',
                    retry_count = max_retries,
                    last_error = 'Integration test failure'
                WHERE tenant_id = ?
                  AND campaign_id = ?
                """, TENANT_A, campaignId);

        mockMvc.perform(
                post("/campaigns/{id}/retry-failures",
                        campaignId)
                    .header("X-Tenant-Id",
                            TENANT_A.toString()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.retriedCount")
                        .value(2));

        assertEquals(2L, jobRepository
                .countByTenantIdAndCampaignIdAndStatus(
                        TENANT_A,
                        campaignId,
                        NotificationStatus.PENDING));

        assertEquals(0L, jobRepository
                .countByTenantIdAndCampaignIdAndStatus(
                        TENANT_A,
                        campaignId,
                        NotificationStatus.FAILED));
    }

    // Test 9: Duplicate recipient protection
    @Test
    void shouldPreventDuplicateNotificationJobs()
            throws Exception {

        String duplicateCsv = """
                recipientId,email,phone
                IT001,alice@example.com,+60123456781
                IT001,alice@example.com,+60123456781
                IT002,bob@example.com,+60123456782
                """;

        UUID campaignId =
                createCampaign(TENANT_A, duplicateCsv);

        assertEquals(2L, jobRepository
                .countByTenantIdAndCampaignId(
                        TENANT_A, campaignId));
    }

    // Test 10: Transaction rollback
    @Test
    @org.springframework.transaction.annotation.Transactional(
            propagation =
                org.springframework.transaction.annotation
                    .Propagation.NOT_SUPPORTED)
    void shouldRollbackCampaignWhenCsvContainsInvalidRow()
            throws Exception {

        String uniqueRecipient =
                "ROLLBACK-" + UUID.randomUUID();

        long campaignsBefore = campaignRepository.count();
        long recipientsBefore = recipientRepository.count();
        long jobsBefore = jobRepository.count();

        String invalidCsv =
                "recipientId,email,phone\n"
                + uniqueRecipient
                + ",valid@example.com,+60123456781\n"
                + "INVALID,invalid-email,+60123456782\n";

        mockMvc.perform(
                multipart("/campaigns")
                    .file(createCsv(invalidCsv))
                    .header("X-Tenant-Id",
                            TENANT_A.toString())
                    .param("name", "Rollback Test")
                    .param("channel", "EMAIL")
                    .param("message", "Test message")
                    .param("transactional", "false"))
                .andExpect(status().isBadRequest());

        assertEquals(campaignsBefore,
                campaignRepository.count());

        assertEquals(recipientsBefore,
                recipientRepository.count());

        assertEquals(jobsBefore,
                jobRepository.count());

        assertTrue(recipientRepository
                .findByTenantIdAndRecipientId(
                        TENANT_A, uniqueRecipient)
                .isEmpty());
    }
}
