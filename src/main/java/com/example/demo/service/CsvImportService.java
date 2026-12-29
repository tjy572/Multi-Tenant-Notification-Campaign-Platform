package com.example.demo.service;

import com.example.demo.dto.RecipientCsvRow;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.function.Consumer;

@Service
public class CsvImportService {

    private static final String DEFAULT_TIMEZONE =
            "Asia/Kuala_Lumpur";

    public void process(
            MultipartFile file,
            Consumer<RecipientCsvRow> consumer) {

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException(
                    "CSV file cannot be empty");
        }

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreEmptyLines(true)
                .setTrim(true)
                .get();

        try (
            Reader reader = new InputStreamReader(
                    file.getInputStream(),
                    StandardCharsets.UTF_8);

            CSVParser parser = format.parse(reader)
        ) {

            if (!parser.getHeaderMap().containsKey("recipientId")
                    || !parser.getHeaderMap().containsKey("email")
                    || !parser.getHeaderMap().containsKey("phone")) {

                throw new IllegalArgumentException(
                    "CSV must contain recipientId, email and phone");
            }

            long rowCount = 0;

            for (CSVRecord record : parser) {

                if (!record.isConsistent()) {
                    throw new IllegalArgumentException(
                            "Invalid CSV column count");
                }

                String recipientId =
                        record.get("recipientId").trim();

                String email =
                        record.get("email").trim();

                String phone =
                        record.get("phone").trim();

                String timezone = DEFAULT_TIMEZONE;

                if (record.isMapped("timezone")) {
                    String value = record.get("timezone").trim();

                    if (!value.isBlank()) {
                        timezone = value;
                    }
                }

                if (recipientId.isBlank()
                        || recipientId.length() > 100) {

                    throw new IllegalArgumentException(
                        "Invalid recipientId at CSV record "
                        + record.getRecordNumber());
                }

                if (email.length() > 255 || phone.length() > 30) {
                    throw new IllegalArgumentException(
                            "Recipient contact value is too long");
                }

                if (timezone.length() > 100) {
                    throw new IllegalArgumentException(
                            "Timezone is too long");
                }

                try {
                    ZoneId.of(timezone);
                } catch (Exception e) {
                    throw new IllegalArgumentException(
                            "Invalid recipient timezone");
                }

                consumer.accept(new RecipientCsvRow(
                        recipientId,
                        email.isBlank() ? null : email,
                        phone.isBlank() ? null : phone,
                        timezone
                ));

                rowCount++;
            }

            if (rowCount == 0) {
                throw new IllegalArgumentException(
                        "CSV contains no recipients");
            }

        } catch (IOException e) {
            throw new IllegalArgumentException(
                    "Unable to read CSV file", e);
        }
    }
}
