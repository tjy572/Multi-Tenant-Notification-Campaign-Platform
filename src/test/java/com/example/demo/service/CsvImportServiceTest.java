package com.example.demo.service;

import com.example.demo.dto.RecipientCsvRow;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CsvImportServiceTest {

    private CsvImportService csvImportService;
    private List<RecipientCsvRow> recipients;

    @BeforeEach
    void setUp() {
        csvImportService = new CsvImportService();
        recipients = new ArrayList<>();
    }

    private MockMultipartFile createCsv(String content) {

        return new MockMultipartFile(
                "file",
                "recipients.csv",
                "text/csv",
                content.getBytes(StandardCharsets.UTF_8));
    }

    // Test 1: Import valid CSV records
    @Test
    void shouldImportValidRecipients() {

        String csv = """
                recipientId,email,phone
                R001,alice@example.com,+60123456781
                R002,bob@example.com,+60123456782
                """;

        csvImportService.process(
                createCsv(csv), recipients::add);

        assertEquals(2, recipients.size());

        assertEquals("R001",
                recipients.get(0).recipientId());

        assertEquals("alice@example.com",
                recipients.get(0).email());

        assertEquals("+60123456781",
                recipients.get(0).phone());

        assertEquals("R002",
                recipients.get(1).recipientId());
    }

    // Test 2: Default timezone
    @Test
    void shouldUseDefaultTimezone() {

        String csv = """
                recipientId,email,phone
                R001,alice@example.com,+60123456781
                """;

        csvImportService.process(
                createCsv(csv), recipients::add);

        assertEquals("Asia/Kuala_Lumpur",
                recipients.get(0).timezone());
    }

    // Test 3: Custom timezone
    @Test
    void shouldAcceptCustomTimezone() {

        String csv = """
                recipientId,email,phone,timezone
                R001,alice@example.com,+60123456781,America/Los_Angeles
                """;

        csvImportService.process(
                createCsv(csv), recipients::add);

        assertEquals("America/Los_Angeles",
                recipients.get(0).timezone());
    }

    // Test 4: Blank timezone
    @Test
    void shouldUseDefaultWhenTimezoneIsBlank() {

        String csv = """
                recipientId,email,phone,timezone
                R001,alice@example.com,+60123456781,
                """;

        csvImportService.process(
                createCsv(csv), recipients::add);

        assertEquals("Asia/Kuala_Lumpur",
                recipients.get(0).timezone());
    }

    // Test 5: Empty CSV file
    @Test
    void shouldRejectEmptyFile() {

        IllegalArgumentException exception =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> csvImportService.process(
                                createCsv(""),
                                recipients::add));

        assertEquals("CSV file cannot be empty",
                exception.getMessage());
    }

    // Test 6: Null CSV file
    @Test
    void shouldRejectNullFile() {

        IllegalArgumentException exception =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> csvImportService.process(
                                null, recipients::add));

        assertEquals("CSV file cannot be empty",
                exception.getMessage());
    }

    // Test 7: Missing required column
    @Test
    void shouldRejectMissingRequiredColumns() {

        String csv = """
                recipientId,email
                R001,alice@example.com
                """;

        IllegalArgumentException exception =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> csvImportService.process(
                                createCsv(csv),
                                recipients::add));

        assertEquals(
                "CSV must contain recipientId, email and phone",
                exception.getMessage());
    }

    // Test 8: Invalid column count
    @Test
    void shouldRejectInvalidColumnCount() {

        String csv = """
                recipientId,email,phone
                R001,alice@example.com
                """;

        IllegalArgumentException exception =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> csvImportService.process(
                                createCsv(csv),
                                recipients::add));

        assertEquals("Invalid CSV column count",
                exception.getMessage());
    }

    // Test 9: Blank recipient ID
    @Test
    void shouldRejectBlankRecipientId() {

        String csv = """
                recipientId,email,phone
                ,alice@example.com,+60123456781
                """;

        IllegalArgumentException exception =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> csvImportService.process(
                                createCsv(csv),
                                recipients::add));

        assertTrue(exception.getMessage()
                .startsWith("Invalid recipientId"));
    }

    // Test 10: Invalid timezone
    @Test
    void shouldRejectInvalidTimezone() {

        String csv = """
                recipientId,email,phone,timezone
                R001,alice@example.com,+60123456781,Invalid/Timezone
                """;

        IllegalArgumentException exception =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> csvImportService.process(
                                createCsv(csv),
                                recipients::add));

        assertEquals("Invalid recipient timezone",
                exception.getMessage());
    }

    // Test 11: CSV contains only headers
    @Test
    void shouldRejectCsvWithoutRecipients() {

        String csv = """
                recipientId,email,phone
                """;

        IllegalArgumentException exception =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> csvImportService.process(
                                createCsv(csv),
                                recipients::add));

        assertEquals("CSV contains no recipients",
                exception.getMessage());
    }

    // Test 12: Blank contact values become null
    @Test
    void shouldConvertBlankContactsToNull() {

        String csv = """
                recipientId,email,phone
                R001,,
                """;

        csvImportService.process(
                createCsv(csv), recipients::add);

        assertEquals(1, recipients.size());

        assertNull(recipients.get(0).email());
        assertNull(recipients.get(0).phone());
    }

    // Test 13: Recipient ID exceeds maximum length
    @Test
    void shouldRejectRecipientIdThatIsTooLong() {

        String csv = "recipientId,email,phone\n"
                + "R".repeat(101)
                + ",alice@example.com,+60123456781\n";

        IllegalArgumentException exception =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> csvImportService.process(
                                createCsv(csv),
                                recipients::add));

        assertTrue(exception.getMessage()
                .startsWith("Invalid recipientId"));
    }

    // Test 14: Email exceeds maximum length
    @Test
    void shouldRejectEmailThatIsTooLong() {

        String csv = "recipientId,email,phone\n"
                + "R001,"
                + "a".repeat(256)
                + ",+60123456781\n";

        IllegalArgumentException exception =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> csvImportService.process(
                                createCsv(csv),
                                recipients::add));

        assertEquals("Recipient contact value is too long",
                exception.getMessage());
    }

    // Test 15: Trim unnecessary whitespace
    @Test
    void shouldTrimRecipientValues() {

        String csv = """
                recipientId,email,phone
                  R001  ,  alice@example.com  ,  +60123456781
                """;

        csvImportService.process(
                createCsv(csv), recipients::add);

        RecipientCsvRow row = recipients.get(0);

        assertEquals("R001", row.recipientId());
        assertEquals("alice@example.com", row.email());
        assertEquals("+60123456781", row.phone());
    }
}
