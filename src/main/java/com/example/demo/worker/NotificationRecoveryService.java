package com.example.demo.worker;

import com.example.demo.repository.NotificationJobRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class NotificationRecoveryService {

    private static final Logger log =
            LoggerFactory.getLogger(
                    NotificationRecoveryService.class);

    private final NotificationJobRepository jobRepository;

    public NotificationRecoveryService(
            NotificationJobRepository jobRepository) {

        this.jobRepository = jobRepository;
    }

    @Scheduled(fixedDelay = 30000, initialDelay = 3000)
    @Transactional
    public void recoverStuckNotifications() {

        Instant cutoff = Instant.now()
                .minusSeconds(120);

        int recovered =
                jobRepository.recoverStuckJobs(cutoff);

        if (recovered > 0) {

            log.warn(
                "Recovered {} stuck notification jobs",
                recovered
            );
        }
    }
}
