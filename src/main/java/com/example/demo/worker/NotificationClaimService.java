package com.example.demo.worker;

import com.example.demo.entity.NotificationJob;
import com.example.demo.enums.NotificationStatus;
import com.example.demo.repository.NotificationJobRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
public class NotificationClaimService {

    private final NotificationJobRepository jobRepository;

    public NotificationClaimService(
            NotificationJobRepository jobRepository) {

        this.jobRepository = jobRepository;
    }

    @Transactional
    public List<NotificationJob> claimPendingJobs() {

        List<NotificationJob> jobs =
                jobRepository.findPendingJobsForUpdate();

        Instant now = Instant.now()
                .truncatedTo(ChronoUnit.MICROS);

        for (NotificationJob job : jobs) {

            job.setStatus(NotificationStatus.PROCESSING);
            job.setProcessingStartedAt(now);
        }

        jobRepository.saveAll(jobs);

        return jobs;
    }
}
